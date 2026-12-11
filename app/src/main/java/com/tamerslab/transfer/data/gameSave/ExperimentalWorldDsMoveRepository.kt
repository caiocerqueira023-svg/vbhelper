package com.tamerslab.transfer.data.gameSave

import androidx.room.withTransaction
import com.tamerslab.data.database.AppDatabase
import com.tamerslab.domain.device_data.DigimonIndividual
import com.tamerslab.domain.device_data.IndividualOrigin
import com.tamerslab.domain.personality.DigimonPersonalityTraits
import com.tamerslab.domain.transfer.*
import com.tamerslab.gamesave.*
import com.tamerslab.gamesave.NdsStoryProfiles
import com.tamerslab.navigation.TransferGameCatalog
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID

enum class WorldDsMoveBlocker { FORMAT, LAST_PARTY_MEMBER, COPY_DIVERGENCE, ONLY_IN_OLDER_COPY, DESTINATION_FULL, WRITE_ACCESS, STALE }
class WorldDsMoveRecoveryRequired : IllegalStateException("Native move requires recovery; retained backups are available")
data class ExperimentalWorldDsMoveResult(val individualId: String, val materialized: Boolean)
data class GameMoveBackup(val operationId: String, val sourceLabel: String?, val createdAt: Long)

/**
 * The newest valid copy is the authority. Older copies may be stale, carry different bytes, or
 * omit the individual; they are repaired or cleared on write but never decide whether a move is
 * allowed.
 */
internal object WorldDsMoveCopyPolicy {
    fun resolve(observation: SaveObservation, record: ObservedDigimon): ObservedDigimon? {
        val identity = record.nativeIdentity ?: return null
        val authority = WorldDsCopySelection.authoritativeCopy(observation)
            ?: return record.takeIf { !it.nativeRecordBase64.isNullOrEmpty() }
        return WorldDsCopySelection.recordsForCopy(observation, authority)
            .singleOrNull { it.nativeIdentity == identity && !it.nativeRecordBase64.isNullOrEmpty() }
    }

    /** True only when the identity exists elsewhere but the authoritative copy no longer owns it. */
    fun onlyOutsideAuthority(observation: SaveObservation, record: ObservedDigimon): Boolean {
        val identity = record.nativeIdentity ?: return false
        val authority = WorldDsCopySelection.authoritativeCopy(observation) ?: return false
        return WorldDsCopySelection.recordsForCopy(observation, authority).none { it.nativeIdentity == identity } &&
            observation.records.any { it.nativeIdentity == identity }
    }
}

/**
 * Which records the storage move accepts: any record the native writer can detach from the save.
 * Research flags never block a move; the exact bytes are preserved and verified by the writer.
 */
internal object WorldDsMoveRecordPolicy {
    fun removable(record: ObservedDigimon): Boolean =
        record.nativeIdentity != null &&
            record.container in setOf(SaveContainer.PARTY, SaveContainer.FARM, SaveContainer.UNASSIGNED)

    /** Only the authoritative copy decides last-member safety; stale copies never mask or create a block. */
    fun keepsUsableRecord(observation: SaveObservation, record: ObservedDigimon): Boolean {
        val authority = WorldDsCopySelection.authoritativeCopy(observation)
        val scoped = if (authority != null) WorldDsCopySelection.recordsForCopy(observation, authority) else observation.records
        return keepsUsableRecord(scoped, record)
    }

    /** An admission needs a free visible party slot in the authoritative copy. */
    fun hasFreePartySlot(observation: SaveObservation, record: ObservedDigimon): Boolean {
        val authority = WorldDsCopySelection.authoritativeCopy(observation)
        val scoped = if (authority != null) WorldDsCopySelection.recordsForCopy(observation, authority) else observation.records
        val cap = NdsStoryProfiles.forObservation(observation)?.partyVisibleCap ?: WorldDsPartyEdits.PARTY_CAP
        return scoped.count { it.container == SaveContainer.PARTY } < cap
    }

    /** The game must keep one usable Digimon after a move; a party removal additionally keeps the party non-empty. */
    fun keepsUsableRecord(records: List<ObservedDigimon>, record: ObservedDigimon): Boolean {
        // Live ownership states (guest, lent, egg, cross-DS) are not usable as the last remaining
        // Digimon; the writer keeps the same rule from the native flags.
        val unusable = setOf(RecordIssue.GUEST_RECORD, RecordIssue.LENT_RECORD,
            RecordIssue.EGG_RECORD, RecordIssue.FOREIGN_RECORD)
        fun usable(container: SaveContainer): List<String?> = records.filter {
            it.container == container && it.issues.none { issue -> issue in unusable }
        }.mapNotNull { it.nativeIdentity }.distinct()
        val party = usable(SaveContainer.PARTY).size
        val farm = usable(SaveContainer.FARM).size
        if (record.container == SaveContainer.PARTY) return party > 1
        if (record.container == SaveContainer.FARM) return party + farm > 1
        val storage = usable(SaveContainer.UNASSIGNED).size + usable(SaveContainer.BANK).size
        return party + storage > 1
    }

    /** Admission accepts exactly the storage records removal accepts. */
    fun admissible(record: ObservedDigimon): Boolean =
        record.container == SaveContainer.UNASSIGNED && removable(record)
}

/**
 * User-requested experimental writer. Performs real source removal and exact native acquisition.
 * Structural/readback verification is implemented; retail game-load/checksum acceptance is unverified.
 */
class ExperimentalWorldDsMoveRepository(
    private val db: AppDatabase,
    private val sources: LinkedGameSaveRepository,
    private val writer: SaveDocumentWrite,
    journalDirectory: File,
    private val materialization: NativeMaterializationRepository? = null,
    private val presentations: NativeSpeciesPresentationRepository? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val journal = ExperimentalEditJournal(journalDirectory, ExperimentalMoveRecord::class.java)
    private val admissions = ExperimentalEditJournal(File(journalDirectory, "admissions"), ExperimentalAdmitRecord::class.java)
    private val mutex = Mutex()
    private val gson = Gson()

    /** The registered snapshot-import profile matching one observation's game/profile/codec. */
    private fun profileFor(observation: SaveObservation): VerifiedSnapshotImportProfile? =
        GameImportAcquisitionRepository.productionProfiles.firstOrNull { it.matches(observation) }

    /** The verified native editor for one observation's layout (World DS or Dawn/Dusk). */
    private fun editorFor(observation: SaveObservation): NativeSaveEditor =
        requireNotNull(NativeSaveEditors.forObservation(observation)) { "No native editor for this game save" }

    suspend fun backups(): List<GameMoveBackup> = journal.records().sortedByDescending { it.createdAt }.map {
        GameMoveBackup(it.operationId, db.linkedGameSaveDao().get(it.sourceId)?.label, it.createdAt)
    }

    suspend fun backupBytes(operationId: String): ByteArray {
        val operation = requireNotNull(journal.records().singleOrNull { it.operationId == operationId })
        val bytes = journal.original(operationId)
        require(hash(bytes) == operation.sourceRevision)
        return bytes
    }

    fun blocker(view: LinkedSaveView, record: ObservedDigimon): WorldDsMoveBlocker? {
        val observation = view.observation ?: return WorldDsMoveBlocker.FORMAT
        if (profileFor(observation) == null) return WorldDsMoveBlocker.FORMAT
        val editor = NativeSaveEditors.forObservation(observation) ?: return WorldDsMoveBlocker.FORMAT
        // Only removal-capable titles may leave the game; insert-only writers are send-only.
        if (!TransferGameCapabilities.hasWiredMover(TransferGameCatalog.identify(observation.gameId, view.source.displayName))) {
            return WorldDsMoveBlocker.FORMAT
        }
        if (view.source.lastError != null) return WorldDsMoveBlocker.STALE
        val resolved = WorldDsMoveCopyPolicy.resolve(observation, record)
            ?: return if (WorldDsMoveCopyPolicy.onlyOutsideAuthority(observation, record))
                WorldDsMoveBlocker.ONLY_IN_OLDER_COPY else WorldDsMoveBlocker.COPY_DIVERGENCE
        if (!editor.supportsRemoval(resolved)) return WorldDsMoveBlocker.FORMAT
        if (!WorldDsMoveRecordPolicy.keepsUsableRecord(observation, resolved)) return WorldDsMoveBlocker.LAST_PARTY_MEMBER
        if (!writer.canWrite(view.source.documentUri, view.source.grantUri)) return WorldDsMoveBlocker.WRITE_ACCESS
        return null
    }

    fun admissionBlocker(view: LinkedSaveView, record: ObservedDigimon): WorldDsMoveBlocker? {
        val observation = view.observation ?: return WorldDsMoveBlocker.FORMAT
        if (profileFor(observation) == null) return WorldDsMoveBlocker.FORMAT
        if (view.source.lastError != null) return WorldDsMoveBlocker.STALE
        val resolved = WorldDsMoveCopyPolicy.resolve(observation, record)
            ?: return if (WorldDsMoveCopyPolicy.onlyOutsideAuthority(observation, record))
                WorldDsMoveBlocker.ONLY_IN_OLDER_COPY else WorldDsMoveBlocker.COPY_DIVERGENCE
        if (!WorldDsMoveRecordPolicy.admissible(resolved)) return WorldDsMoveBlocker.FORMAT
        if (!WorldDsMoveRecordPolicy.hasFreePartySlot(observation, resolved)) return WorldDsMoveBlocker.DESTINATION_FULL
        if (!writer.canWrite(view.source.documentUri, view.source.grantUri)) return WorldDsMoveBlocker.WRITE_ACCESS
        return null
    }

    /** Admits an unreferenced storage record to the party in place: same durable journal choreography
     *  as a move, but no vault acquisition, snapshot or materialization — the save keeps the record. */
    suspend fun admit(sourceId: String, expectedRevision: String, recordKey: String) =
        withContext(Dispatchers.IO) { mutex.withLock { sources.withMoveSourceLock(sourceId) { capture ->
            reconcileAdmissions(sourceId, capture)
            capture().use { captured ->
                val observed = captured.observation
                if (observed.contentRevision != expectedRevision) throw ImportSourceChangedException()
                val source = requireNotNull(db.linkedGameSaveDao().get(sourceId))
                val requested = requireNotNull(observed.records.singleOrNull { it.recordKey == recordKey })
                val record = requireNotNull(WorldDsMoveCopyPolicy.resolve(observed, requested)) { "The authoritative copy does not contain this record" }
                require(admissionBlocker(LinkedSaveView(source, observed), record) == null) { "Native admission is unavailable for this record" }
                val original = requireNotNull(captured.container).copyOf()
                val editor = editorFor(observed)
                val admission = editor.admitToParty(original, observed.contentRevision, record.recordKey)
                val candidate = admission.candidateBytes
                try {
                    var operation = ExperimentalAdmitRecord(UUID.randomUUID().toString(), sourceId, source.documentKey,
                        observed.contentRevision, admission.candidateRevision, observed, record, clock())
                    admissions.prepare(operation, original, candidate)
                    val backup = admissions.original(operation.operationId)
                    try { check(hash(backup) == operation.sourceRevision) } finally { backup.fill(0) }
                    operation = operation.copy(phase = "BACKED_UP"); admissions.update(operation)
                    // Fresh provider read immediately before truncation/write, while relinks and other app moves are locked.
                    // Companion writes check the same revision atomically, so they can skip this extra read.
                    if (!writer.verifiesRevisionOnWrite(source.documentUri))
                        capture().use { check(it.observation.contentRevision == operation.sourceRevision) { "Source changed before write" } }
                    operation = operation.copy(phase = "WRITING"); admissions.update(operation)
                    try {
                        val confirmed = writer.write(source.documentUri, candidate, operation.sourceRevision)
                        // A companion read-back hash equal to the candidate revision proves the exact
                        // bytes landed, so only local writers (null) need the full reread.
                        if (confirmed != operation.candidateRevision) {
                            capture().use { reread ->
                                check(reread.observation.contentRevision == operation.candidateRevision)
                                check(requireNotNull(reread.container).contentEquals(candidate))
                                check(requireNotNull(reread.observation.records.singleOrNull { it.recordKey == recordKey }).container == SaveContainer.PARTY)
                            }
                        }
                        operation = operation.copy(phase = "ACKNOWLEDGED"); admissions.update(operation)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        android.util.Log.e("WorldDsMove", "admission recovery required", failure)
                        admissions.update(operation.copy(phase = "RECOVERY_REQUIRED"))
                        throw WorldDsMoveRecoveryRequired()
                    }
                } finally { original.fill(0); candidate.fill(0) }
            }
        } } }

    suspend fun move(sourceId: String, expectedRevision: String, recordKey: String): ExperimentalWorldDsMoveResult =
        withContext(Dispatchers.IO) { mutex.withLock { sources.withMoveSourceLock(sourceId) { capture ->
            reconcile(sourceId, capture)
            capture().use { captured ->
                val observed = captured.observation
                if (observed.contentRevision != expectedRevision) throw ImportSourceChangedException()
                val source = requireNotNull(db.linkedGameSaveDao().get(sourceId))
                val requested = requireNotNull(observed.records.singleOrNull { it.recordKey == recordKey })
                val record = requireNotNull(WorldDsMoveCopyPolicy.resolve(observed, requested)) { "The authoritative copy does not contain this record" }
                if (!TransferGameCapabilities.hasWiredMover(TransferGameCatalog.identify(observed.gameId, source.displayName))) {
                    throw IllegalStateException("This game's native removal writer is disabled")
                }
                require(blocker(LinkedSaveView(source, observed), record) == null) { "Native move is unavailable for this record" }
                val original = requireNotNull(captured.container).copyOf()
                val editor = editorFor(observed)
                val profile = requireNotNull(profileFor(observed))
                val removal = editor.removeRecord(original, observed.contentRevision, record.recordKey)
                val candidate = removal.candidateBytes
                try {
                    val bindings = db.nativeGameArchiveDao().bindings(sourceId, source.documentKey, observed.gameId,
                        observed.formatProfile, profile.identityScheme, listOf(profile.nativeIdentity(record)))
                    require(bindings.size <= 1)
                    val binding = bindings.singleOrNull()
                    if (binding != null) {
                        // A matching presence is the return journey; any other away state blocks the move.
                        if (db.nativeMaterializationDao().isAway(binding.individualId)) {
                            val presence = db.nativeMaterializationDao().presence(binding.individualId)
                            require(presence != null && (presence.sourceId == sourceId || presence.documentKey == source.documentKey))
                        }
                        // The individual's in-game state may legitimately change between acquisitions; acquire()
                        // keeps a fresh snapshot for this exact source revision instead of rejecting the move.
                    }
                    val presented = presentations?.sources(LinkedSaveView(source, observed))?.get(record.recordKey)
                    var operation = ExperimentalMoveRecord(UUID.randomUUID().toString(), sourceId, source.documentKey,
                        observed.contentRevision, removal.candidateRevision, observed, record,
                        binding?.individualId ?: UUID.randomUUID().toString(), binding?.bindingId ?: UUID.randomUUID().toString(),
                        presented?.species?.id, clock(), presented?.authority)
                    journal.prepare(operation, original, candidate)
                    val backup = journal.original(operation.operationId)
                    try { check(hash(backup) == operation.sourceRevision) } finally { backup.fill(0) }
                    operation = operation.copy(phase = "BACKED_UP"); journal.update(operation)
                    // Fresh provider read immediately before truncation/write, while relinks and other app moves are locked.
                    // Companion writes check the same revision atomically, so they can skip this extra read.
                    if (!writer.verifiesRevisionOnWrite(source.documentUri))
                        capture().use { check(it.observation.contentRevision == operation.sourceRevision) { "Source changed before write" } }
                    operation = operation.copy(phase = "WRITING"); journal.update(operation)
                    try {
                        val confirmed = writer.write(source.documentUri, candidate, operation.sourceRevision)
                        if (confirmed != operation.candidateRevision) {
                            capture().use { reread ->
                                check(reread.observation.contentRevision == operation.candidateRevision)
                                check(requireNotNull(reread.container).contentEquals(candidate))
                                val editedCopy = record.nativeParameters?.saveBlock
                                check(reread.observation.records.none {
                                    it.nativeIdentity == record.nativeIdentity &&
                                        (editedCopy == null || it.nativeParameters?.saveBlock == editedCopy)
                                })
                            }
                        }
                        operation = operation.copy(phase = "SOURCE_VERIFIED"); journal.update(operation)
                        val snapshot = acquire(operation, original)
                        operation = operation.copy(phase = "ACKNOWLEDGED"); journal.update(operation)
                        ExperimentalWorldDsMoveResult(operation.individualId,
                            materialize(snapshot, operation.canonicalSpeciesId, operation.canonicalAuthority))
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        android.util.Log.e("WorldDsMove", "move recovery required for ${operation.record.recordKey}", failure)
                        journal.update(operation.copy(phase = "RECOVERY_REQUIRED"))
                        throw WorldDsMoveRecoveryRequired()
                    }
                } finally { original.fill(0); candidate.fill(0) }
            }
        } } }

    /** Resume acquisition only after exact candidate persistence; never overwrite a newer external save. */
    suspend fun recover(sourceId: String) = withContext(Dispatchers.IO) {
        mutex.withLock { sources.withMoveSourceLock(sourceId) { capture ->
            reconcile(sourceId, capture)
            reconcileAdmissions(sourceId, capture)
        } }
    }

    /** An admission holds no vault artifact: the save on disk is the only truth. Interrupted
     *  operations are verified when the candidate landed, then abandoned either way. */
    private suspend fun reconcileAdmissions(sourceId: String, capture: suspend () -> CapturedSave) {
        for (operation in admissions.pending(sourceId)) {
            if (operation.phase == "RECOVERY_REQUIRED" &&
                db.linkedGameSaveDao().get(sourceId)?.documentKey == operation.documentKey) {
                val revision = capture().use { it.observation.contentRevision }
                if (revision == operation.candidateRevision) {
                    val original = admissions.original(operation.operationId)
                    val candidate = admissions.candidate(operation.operationId)
                    try {
                        check(hash(original) == operation.sourceRevision && hash(candidate) == operation.candidateRevision)
                        val editor = requireNotNull(NativeSaveEditors.forObservation(operation.observation))
                        val rebuilt = editor.admitToParty(original, operation.sourceRevision, operation.record.recordKey)
                        check(rebuilt.candidateBytes.contentEquals(candidate))
                    } finally { original.fill(0); candidate.fill(0) }
                }
            }
            admissions.update(operation.copy(phase = "ABORTED"))
        }
    }

    private suspend fun reconcile(sourceId: String, capture: suspend () -> CapturedSave) {
        for (operation in journal.pending(sourceId)) {
            if (operation.phase in setOf("PREPARED", "BACKED_UP")) {
                journal.update(operation.copy(phase = "ABORTED"))
                continue // No external write can precede the durable WRITING checkpoint.
            }
            val source = requireNotNull(db.linkedGameSaveDao().get(sourceId))
            if (source.documentKey != operation.documentKey) throw WorldDsMoveRecoveryRequired()
            val revision = capture().use { it.observation.contentRevision }
            when (revision) {
                operation.sourceRevision -> journal.update(operation.copy(phase = "ABORTED"))
                operation.candidateRevision -> {
                    val original = journal.original(operation.operationId)
                    val candidate = journal.candidate(operation.operationId)
                    try {
                        check(hash(original) == operation.sourceRevision && hash(candidate) == operation.candidateRevision)
                        val editor = requireNotNull(NativeSaveEditors.forObservation(operation.observation))
                        val rebuilt = editor.removeRecord(original, operation.sourceRevision, operation.record.recordKey)
                        check(rebuilt.candidateBytes.contentEquals(candidate))
                        val snapshot = try {
                            acquire(operation, original)
                        } catch (failure: Exception) {
                            android.util.Log.e("WorldDsMove", "resume acquisition failed for ${operation.record.recordKey}", failure)
                            throw failure
                        }
                        journal.update(operation.copy(phase = "ACKNOWLEDGED"))
                        materialize(snapshot, operation.canonicalSpeciesId, operation.canonicalAuthority)
                    } finally { original.fill(0); candidate.fill(0) }
                }
                else -> throw WorldDsMoveRecoveryRequired()
            }
        }
    }

    private suspend fun acquire(operation: ExperimentalMoveRecord, original: ByteArray): Long = db.withTransaction {
        val profile = requireNotNull(profileFor(operation.observation))
        val decoded = requireNotNull(NativeSaveEditors.forObservation(operation.observation)).read(original)
        check(profile.matches(decoded) && decoded.contentRevision == operation.sourceRevision)
        // The journaled record was reviewed against a selected copy; the raw image may still flag its
        // blocks as ambiguous. Only the record's own content must match, never its review state.
        val decodedRecord = decoded.records.singleOrNull { it.recordKey == operation.record.recordKey }
        check(decodedRecord != null && decodedRecord.nativeRecordBase64 == operation.record.nativeRecordBase64 &&
            decodedRecord.nativeIdentity == operation.record.nativeIdentity &&
            decodedRecord.container == operation.record.container && decodedRecord.position == operation.record.position)
        val dao = db.nativeGameArchiveDao()
        val record = operation.record
        var binding = dao.binding(operation.bindingId)
        if (binding == null) {
            check(db.digimonIndividualDao().getIndividual(operation.individualId) == null)
            check(db.digimonIndividualDao().insert(DigimonIndividual(operation.individualId, operation.createdAt,
                nickname = record.storedName.takeIf(String::isNotEmpty), originKind = IndividualOrigin.IMPORTED)) != -1L)
            val personality = profile.initialAppPersonality(record, operation.individualId)
            db.digimonIndividualDao().upsertPersonality(DigimonPersonalityTraits(operation.individualId, personality, operation.createdAt))
            binding = ExternalIndividualBinding(operation.bindingId, operation.sourceId, operation.documentKey, operation.observation.gameId,
                operation.observation.formatProfile, profile.identityScheme, profile.nativeIdentity(record), operation.individualId,
                operation.createdAt, "PROVISIONAL")
            dao.insertBinding(binding)
        }
        check(binding.individualId == operation.individualId && binding.nativeIdentity == profile.nativeIdentity(record) &&
            binding.gameId == operation.observation.gameId && binding.formatProfile == operation.observation.formatProfile &&
            (binding.sourceId == operation.sourceId || binding.documentKey == operation.documentKey))
        val individual = requireNotNull(db.digimonIndividualDao().getIndividual(operation.individualId))
        if (individual.nickname == null && record.storedName.isNotEmpty()) dao.updateNickname(operation.individualId, record.storedName)
        val latest = dao.latestSnapshots(listOf(binding.bindingId)).singleOrNull()
        val snapshotId = if (latest?.contentRevision == operation.sourceRevision && latest.recordKey == record.recordKey) latest.id else {
            val personality = requireNotNull(db.digimonIndividualDao().getPersonality(operation.individualId))
            dao.insertSnapshot(NativeGameSnapshot(individualId = operation.individualId, bindingId = binding.bindingId,
                sourceLabel = requireNotNull(db.linkedGameSaveDao().get(operation.sourceId)).label, contentRevision = operation.sourceRevision,
                codecVersion = operation.observation.codecVersion, recordKey = record.recordKey, recordJson = gson.toJson(record),
                nativePersonalityId = record.personalityId, mappedPersonality = personality.personalityType.name, importedAt = operation.createdAt))
        }
        val receipts = db.saveImportDraftDao().receipts(operation.sourceId, operation.sourceRevision,
            operation.observation.formatProfile, operation.observation.codecVersion)
        val receipt = receipts.singleOrNull { it.recordKey == record.recordKey }
        if (receipt == null) db.saveImportDraftDao().insertReceipt(GameImportItemReceipt(UUID.randomUUID().toString(), operation.sourceId,
            operation.sourceRevision, operation.observation.formatProfile, operation.observation.codecVersion, record.recordKey,
            operation.individualId, operation.createdAt))
        else check(receipt.individualId == operation.individualId)
        if (db.transferContinuityDao().containerForSnapshot(snapshotId) == null)
            NativeContainerRepository(db).retain(CapturedSave(operation.observation, original), listOf(snapshotId))
        // The exact native record is verified back inside Storage; the endpoint no longer holds it.
        db.nativeMaterializationDao().clearPresence(operation.individualId)
        snapshotId
    }

    private suspend fun materialize(snapshotId: Long, canonicalId: String?, authority: String?): Boolean {
        val repository = materialization ?: return false
        // The native acquisition is already durable at this point. A presentation/materialization
        // failure must never turn a completed move into "recovery required" or block the source.
        runCatching { repository.applyWorldDsReturn(snapshotId, canonicalId, authority ?: "GAME_TABLE") }
            .onFailure { android.util.Log.e("WorldDsMove", "return materialization failed", it) }
            .getOrDefault(false)
        if (canonicalId == null) return false
        return try {
            val mapping = repository.mapping(snapshotId) ?: repository.saveMapping(snapshotId, canonicalId,
                authority ?: "USER_CONFIRMED")
            when (repository.readiness(mapping)) {
                NativeMaterializationReadiness.READY -> { repository.materialize(mapping); true }
                NativeMaterializationReadiness.ALREADY_MATERIALIZED -> true
                else -> false
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { false } // Exact native acquisition is already durable even if appearance is unavailable.
    }

    private fun hash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }
}

