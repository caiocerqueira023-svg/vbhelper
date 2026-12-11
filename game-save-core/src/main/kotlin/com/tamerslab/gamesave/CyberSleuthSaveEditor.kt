package com.tamerslab.gamesave

import java.security.MessageDigest
import java.util.Base64

/**
 * A revision-bound Cyber Sleuth edit. The editor never writes a file: it returns the edited
 * container bytes and keeps the exact original container bytes for a byte-exact undo.
 */
class CyberSleuthPendingEdit internal constructor(
    override val sourceRevision: String,
    override val candidateRevision: String,
    override val recordKey: String,
    override val nativeIdentity: String?,
    private val originalContainer: ByteArray,
    candidateContainer: ByteArray,
) : NativeSavePendingEdit {
    private val candidate = candidateContainer.copyOf()

    override val candidateBytes: ByteArray get() = candidate.copyOf()

    internal fun originalBytes(): ByteArray = originalContainer.copyOf()
}

/**
 * Native editor for Digimon Story: Cyber Sleuth Complete Edition saves (PC Steam encrypted and
 * Switch plaintext). Both story blocks (Cyber Sleuth at 0xB010, Hacker's Memory at
 * 0xB010 + stride) are reachable through their records; every edit is applied to the decrypted
 * image and re-encoded into the **same** container the source used, so a PC save stays encrypted
 * with `@Lilimon` and a Switch save stays plaintext, and the file length never changes (SPEC §15).
 *
 * Record creation and deletion are structural only and their in-game acceptance is **unverified**
 * (SPEC §6.2/§15.2, STATUS §3–§5): the shipped reference editor never writes `isFilled`, so no
 * public tool proves the retail game accepts a created or deleted record. They are exposed as
 * experimental: [SaveCapabilities.canRemove]/[SaveCapabilities.canInsert] stay false. Removal
 * zero-fills the slot and, for the bank, keeps `bankSize` equal to the filled record count
 * (SPEC §6.3). Creation assigns `uniqueId = max over both story blocks + 1` (SPEC §6.4) and
 * writes `isFilled = 1`.
 *
 * The interface has no story-block selector, so an insertion targets the block the destination
 * already uses for the requested container (more records wins), then the more populated block,
 * and Cyber Sleuth on a tie. The chosen block is visible in the returned record key (`cs:` /
 * `hm:`) and native identity (`cs-uid:` / `hm-uid:`).
 */
object CyberSleuthSaveEditor : NativeSaveEditor {
    override val gameId: String = CyberSleuthSaveReader.GAME_ID
    override val formatProfile: String = CyberSleuthSaveReader.PROFILE
    override val codecVersion: Int = CyberSleuthSaveReader.CODEC_VERSION
    override val partyVisibleCap: Int = CyberSleuthSaveReader.PARTY_COUNT

    /** Field Guide seen-data array: absolute 0x9CC, 400 entries of {u32 entryId; u16 state; u16 pad}. */
    private const val FIELD_GUIDE_BASE = 0x9CC
    private const val FIELD_GUIDE_COUNT = 400
    /** SeenData state 2 = obtained in the reference editor's enum. */
    private const val FIELD_GUIDE_OBTAINED = 2

    override fun read(bytes: ByteArray): SaveObservation = CyberSleuthSaveReader().read(bytes)

    override fun supportsContainer(container: SaveContainer): Boolean =
        container == SaveContainer.PARTY || container == SaveContainer.BANK || container == SaveContainer.FARM

    override fun supportsRemoval(record: ObservedDigimon): Boolean {
        if (record.nativeIdentity == null) return false
        val raw = decodeNativeRecord(record.nativeRecordBase64) ?: return false
        val strideOk = raw.size == CyberSleuthLayout.RECORD_BYTES || raw.size == CyberSleuthLayout.FARM_RECORD_BYTES
        return strideOk && (raw[0].toInt() and 0xFF) != 0
    }

    override fun removeRecord(source: ByteArray, observedRevision: String, recordKey: String): NativeSavePendingEdit {
        val decoded = CyberSleuthContainer.decodeDetected(source)
        val plain = decoded.plain
        try {
            if (revision(source) != observedRevision) {
                throw IllegalArgumentException("Source changed; read it again before planning a move")
            }
            val observation = CyberSleuthSaveReader().read(source)
            val record = observation.records.singleOrNull { it.recordKey == recordKey }
                ?: throw IllegalArgumentException("No such native record")
            require(supportsRemoval(record)) { "This record has no native identity and cannot be detached" }
            val location = CyberSleuthLayout.locate(recordKey, decoded.platform)
            val nativeUniqueId = CyberSleuthLayout.u32(plain,
                location.offset + CyberSleuthLayout.digimonOffset(location.kind) + CyberSleuthLayout.D_UNIQUE_ID)
            require(nativeUniqueId == record.identityCandidate) {
                "The native record changed since it was observed; read it again"
            }
            val edited = plain.copyOf()
            // isFilled = 0 and the whole slot zeroed (SPEC section 6.2 [GUESS]); the
            // story bank capacity (`bankSize`) is a separate unlocked-slot count and is
            // intentionally left untouched.
            edited.fill(0, location.offset, location.offset + location.stride)
            val candidate = encodeChecked(edited, decoded.platform)
            val reread = CyberSleuthSaveReader().read(candidate)
            check(reread.records.none { it.recordKey == recordKey }) {
                "Removal left the Cyber Sleuth record readable in the edited container"
            }
            return CyberSleuthPendingEdit(observedRevision, revision(candidate), recordKey,
                record.nativeIdentity, source.copyOf(), candidate)
        } finally {
            plain.fill(0)
        }
    }

    /**
     * Inserts a retained native record. Cyber Sleuth has no creation-hash equivalent: every insert
     * receives a fresh `uniqueId` (SPEC §6.4), so this behaves exactly like [insertGenerated].
     */
    override fun supportsStorySelection(): Boolean = true

    override fun insertRetained(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?): NativeSavePendingEdit =
        insert(destination, observedRevision, recordBase64, container, story = null, identityFloor = 0)

    override fun insertGenerated(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?): NativeSavePendingEdit =
        insert(destination, observedRevision, recordBase64, container, story = null, identityFloor = 0)

    override fun insertRetained(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?, story: Int?): NativeSavePendingEdit =
        insert(destination, observedRevision, recordBase64, container, story, identityFloor = 0)

    override fun insertGenerated(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?, story: Int?): NativeSavePendingEdit =
        insert(destination, observedRevision, recordBase64, container, story, identityFloor = 0)

    override fun insertRetained(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?, story: Int?, identityFloor: Long): NativeSavePendingEdit =
        insert(destination, observedRevision, recordBase64, container, story, identityFloor)

    override fun insertGenerated(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?, story: Int?, identityFloor: Long): NativeSavePendingEdit =
        insert(destination, observedRevision, recordBase64, container, story, identityFloor)

    override fun replaceRetained(destination: ByteArray, observedRevision: String,
        recordBase64: String): NativeSavePendingEdit {
        val decoded = CyberSleuthContainer.decodeDetected(destination)
        val plain = decoded.plain
        try {
            if (revision(destination) != observedRevision) {
                throw IllegalArgumentException("Destination changed; read it again")
            }
            val observation = CyberSleuthSaveReader().read(destination)
            val raw = decodeNativeRecord(recordBase64)
                ?.let(CyberSleuthRecordFactory::ensureDefaultMoves)
                ?: throw IllegalArgumentException("A Cyber Sleuth record must be valid base64 native record bytes")
            require(raw.size == CyberSleuthLayout.RECORD_BYTES || raw.size == CyberSleuthLayout.FARM_RECORD_BYTES) {
                "A Cyber Sleuth record is exactly 0x240 (party/bank/guest) or 0x244 (farm) bytes"
            }
            val rawDigimon = CyberSleuthLayout.digimonOffset(
                if (raw.size == CyberSleuthLayout.FARM_RECORD_BYTES) CyberSleuthSlotKind.FARM else CyberSleuthSlotKind.BANK
            )
            val rawUniqueId = CyberSleuthLayout.u32(raw, rawDigimon + CyberSleuthLayout.D_UNIQUE_ID)
            val rawSpecies = CyberSleuthLayout.u32(raw, rawDigimon + CyberSleuthLayout.D_SPECIES)
            val rawName = readStoredName(raw)
            val candidates = observation.records.filter { it.identityCandidate == rawUniqueId }
            val existing = when {
                candidates.size == 1 -> candidates.single()
                candidates.isEmpty() -> throw IllegalArgumentException("The destination does not own this record identity")
                else -> candidates.singleOrNull { it.nativeSpeciesId == rawSpecies && it.storedName == rawName }
                    ?: throw IllegalArgumentException(
                        "The destination contains several records with this native identity; replace by record key instead")
            }
            val location = CyberSleuthLayout.locate(existing.recordKey, decoded.platform)
            val nativeUniqueId = CyberSleuthLayout.u32(plain,
                location.offset + CyberSleuthLayout.digimonOffset(location.kind) + CyberSleuthLayout.D_UNIQUE_ID)
            val edited = plain.copyOf()
            val normalized = normalizeForContainer(raw, location.kind, nativeUniqueId)
            // Preserve the destination's filled byte: a replacement never creates or deletes.
            normalized[0] = edited[location.offset]
            normalized.copyInto(edited, location.offset)
            markFieldGuide(edited, decoded.platform, rawSpecies)
            val candidate = encodeChecked(edited, decoded.platform)
            val reread = CyberSleuthSaveReader().read(candidate)
            val replaced = reread.records.singleOrNull { it.recordKey == existing.recordKey }
            check(replaced != null && replaced.nativeIdentity == existing.nativeIdentity &&
                replaced.nativeSpeciesId == rawSpecies && replaced.storedName == rawName) {
                "The Cyber Sleuth replacement did not read back in place"
            }
            return CyberSleuthPendingEdit(observedRevision, revision(candidate), existing.recordKey,
                existing.nativeIdentity, destination.copyOf(), candidate)
        } finally {
            plain.fill(0)
        }
    }

    override fun admitToParty(source: ByteArray, observedRevision: String, recordKey: String): NativeSavePendingEdit =
        throw UnsupportedOperationException("Cyber Sleuth party admission is not implemented")

    override fun restore(candidate: ByteArray, edit: NativeSavePendingEdit): ByteArray {
        val pending = edit as? CyberSleuthPendingEdit
            ?: throw IllegalArgumentException("Edit does not belong to the Cyber Sleuth layout")
        require(revision(candidate) == pending.candidateRevision) {
            "Candidate changed; an old undo cannot be applied"
        }
        return pending.originalBytes()
    }

    // ── insertion ───────────────────────────────────────────────────────

    private fun insert(source: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?, story: Int? = null, identityFloor: Long = 0): NativeSavePendingEdit {
        val decoded = CyberSleuthContainer.decodeDetected(source)
        val plain = decoded.plain
        try {
            if (revision(source) != observedRevision) {
                throw IllegalArgumentException("Destination changed; read it again")
            }
            val requested = container ?: SaveContainer.BANK
            require(supportsContainer(requested)) { "Cyber Sleuth insertion supports party, bank and farm only" }
            val observation = CyberSleuthSaveReader().read(source)
            val raw = decodeNativeRecord(recordBase64)
                ?.let(CyberSleuthRecordFactory::ensureDefaultMoves)
                ?: throw IllegalArgumentException("A Cyber Sleuth record must be valid base64 native record bytes")
            require(raw.size == CyberSleuthLayout.RECORD_BYTES || raw.size == CyberSleuthLayout.FARM_RECORD_BYTES) {
                "A Cyber Sleuth record is exactly 0x240 (party/bank/guest) or 0x244 (farm) bytes"
            }
            val kind = kindOf(requested)
            val block = chooseStoryBlock(observation, kind, story)
            val storyBase = CyberSleuthLayout.storyBase(block, decoded.platform)
            val slot = firstFreeSlot(plain, storyBase, kind)
                ?: throw IllegalArgumentException("The Cyber Sleuth ${kind.prefix} is full")
            // Keep the new uid above every id already bound in the app archive for this document, so
            // restoring an older save cannot make a new send reuse a stale archive identity.
            val uniqueId = maxOf(nextUniqueId(observation), identityFloor + 1)
            val edited = plain.copyOf()
            val offset = CyberSleuthLayout.recordOffset(storyBase, kind, slot)
            val normalized = normalizeForContainer(raw, kind, uniqueId)
            normalized.copyInto(edited, offset)
            markFieldGuide(edited, decoded.platform, CyberSleuthLayout.u32(raw, CyberSleuthLayout.digimonOffset(kind) + CyberSleuthLayout.D_SPECIES))
            val candidate = encodeChecked(edited, decoded.platform)
            val identity = "${CyberSleuthLayout.blockPrefix(block)}-uid:$uniqueId"
            val recordKey = CyberSleuthLayout.recordKey(block, kind, slot)
            val reread = CyberSleuthSaveReader().read(candidate)
            val inserted = reread.records.singleOrNull { it.recordKey == recordKey }
            check(inserted != null && inserted.nativeIdentity == identity && inserted.container == requested) {
                "The Cyber Sleuth insertion did not read back in the edited container"
            }
            return CyberSleuthPendingEdit(observedRevision, revision(candidate), recordKey, identity,
                source.copyOf(), candidate)
        } finally {
            plain.fill(0)
        }
    }

    /**
     * Mark an inserted/replaced species as obtained in the Field Guide.
     *
     * The seen array is keyed by its own `entryId` field and the scan list by `speciesId`; mods
     * change both the entry count and the ordering (the reference cheat counts 351 guide slots
     * against 346 scan slots on retail), so a positional index from one array must never be trusted
     * for a write into the other. The seen state is therefore written only into the entry whose
     * entryId is the species, and the scan index is used only to claim an entry no Digimon owns yet
     * (entryId 0). An entry claimed by a different id belongs to another Digimon and is never
     * touched, so a transfer can no longer mutate an unrelated guide entry. Scan data is never
     * written: a transfer registers ownership, it must not fabricate encounter progress, so the
     * player never receives a free 200% scan for a species that arrived over a transfer. A species
     * without a scan slot (mods that did not add one) is left alone rather than guessed.
     */
    private fun markFieldGuide(plain: ByteArray, platform: CyberSleuthPlatform, speciesId: Long) {
        if (speciesId !in 1L..65535L) return
        val seen = seenEntryForSpecies(plain, platform, speciesId) ?: return
        // An unclaimed slot becomes a well-formed entry: the id is what the game keys the state on.
        if (CyberSleuthLayout.u32(plain, seen) == 0L) CyberSleuthLayout.putU32(plain, seen, speciesId)
        val state = CyberSleuthLayout.u16(plain, seen + 4)
        if (state < FIELD_GUIDE_OBTAINED) CyberSleuthLayout.putU16(plain, seen + 4, FIELD_GUIDE_OBTAINED)
    }

    /**
     * The seen-data offset for a species, or null when this editor must not touch the guide. A
     * registered species is found by key regardless of how a mod reordered the guide relative to
     * the scan list; the scan index only ever claims an unclaimed (entryId 0) slot.
     */
    private fun seenEntryForSpecies(plain: ByteArray, platform: CyberSleuthPlatform, speciesId: Long): Int? {
        for (index in 0 until FIELD_GUIDE_COUNT) {
            val at = FIELD_GUIDE_BASE + index * 8
            if (at + 8 > plain.size) break
            if (CyberSleuthLayout.u32(plain, at) == speciesId) return at
        }
        val guideIndex = scanIndexForSpecies(plain, platform, speciesId.toInt()) ?: return null
        val at = FIELD_GUIDE_BASE + guideIndex * 8
        if (at + 8 > plain.size) return null
        return if (CyberSleuthLayout.u32(plain, at) == 0L) at else null
    }

    private fun scanIndexForSpecies(plain: ByteArray, platform: CyberSleuthPlatform, species: Int): Int? {
        for (block in 0 until CyberSleuthLayout.STORY_BLOCK_COUNT) {
            val story = CyberSleuthLayout.storyBase(block, platform)
            for (index in 0 until FIELD_GUIDE_COUNT) {
                val at = story + index * 4
                if (at + 4 > plain.size) break
                if (CyberSleuthLayout.u16(plain, at) == species) return index
            }
        }
        return null
    }

    /** Use the explicit story block when the caller selected one; otherwise infer from the destination. */
    private fun chooseStoryBlock(observation: SaveObservation, kind: CyberSleuthSlotKind, requested: Int? = null): Int {
        if (requested != null) return requested.coerceIn(0, 1)
        fun inKind(block: Int): Int {
            val prefix = "${CyberSleuthLayout.blockPrefix(block)}:${kind.prefix}:"
            return observation.records.count { it.recordKey.startsWith(prefix) }
        }
        fun total(block: Int): Int {
            val prefix = "${CyberSleuthLayout.blockPrefix(block)}:"
            return observation.records.count { it.recordKey.startsWith(prefix) }
        }
        val csKind = inKind(0)
        val hmKind = inKind(1)
        if (csKind != hmKind) return if (hmKind > csKind) 1 else 0
        return if (total(1) > total(0)) 1 else 0
    }

    /**
     * First slot the record can occupy. Bank insertion is limited to the stored `bankSize`: a retail
     * save showed `bankSize` = 125 with only 23 filled bank entries, so the field is the number of
     * unlocked bank slots/capacity, not the filled count (the per-record isFilled byte is authority).
     */
    private fun firstFreeSlot(plain: ByteArray, storyBase: Int, kind: CyberSleuthSlotKind): Int? {
        val limit = if (kind == CyberSleuthSlotKind.BANK) bankCapacity(plain, storyBase) else kind.count
        for (slot in 0 until minOf(limit, kind.count)) {
            val offset = CyberSleuthLayout.recordOffset(storyBase, kind, slot)
            if (!CyberSleuthLayout.isFilled(plain, offset)) return slot
        }
        return null
    }

    /** Stored bank capacity; unknown/out-of-range values fall back to the full 300-slot array. */
    private fun bankCapacity(plain: ByteArray, storyBase: Int): Int {
        val stored = CyberSleuthLayout.u32(plain, storyBase + CyberSleuthLayout.BANK_SIZE_OFFSET).toInt()
        return if (stored in 1..CyberSleuthSlotKind.BANK.count) stored else CyberSleuthSlotKind.BANK.count
    }

    /** `uniqueId = max(existing uniqueId across both story blocks) + 1`, starting at 1 (SPEC §6.4). */
    private fun nextUniqueId(observation: SaveObservation): Long {
        var max = 0L
        for (record in observation.records) if (record.identityCandidate > max) max = record.identityCandidate
        return max + 1
    }

    // ── record shapes ───────────────────────────────────────────────────

    /**
     * Farm records carry a third opaque word before the Digimon block (`+0x10` instead of `+0x0C`,
     * SPEC §6), so a 0x244 record and a 0x240 record are converted when crossing containers.
     */
    private fun normalizeForContainer(raw: ByteArray, kind: CyberSleuthSlotKind, uniqueId: Long): ByteArray {
        val main = if (raw.size == CyberSleuthLayout.FARM_RECORD_BYTES) farmToMain(raw) else raw.copyOf()
        val record = if (kind == CyberSleuthSlotKind.FARM) mainToFarm(main) else main
        record[0] = 1 // isFilled
        CyberSleuthLayout.putU32(record,
            CyberSleuthLayout.digimonOffset(kind) + CyberSleuthLayout.D_UNIQUE_ID, uniqueId)
        return record
    }

    private fun farmToMain(farm: ByteArray): ByteArray {
        require(farm.size == CyberSleuthLayout.FARM_RECORD_BYTES) { "Not a Cyber Sleuth farm record" }
        val main = ByteArray(CyberSleuthLayout.RECORD_BYTES)
        farm.copyInto(main, 0, 0, CyberSleuthLayout.DIGIMON_OFFSET_MAIN) // isFilled/pad, field4, field5
        farm.copyInto(main, CyberSleuthLayout.DIGIMON_OFFSET_MAIN,
            CyberSleuthLayout.DIGIMON_OFFSET_FARM, CyberSleuthLayout.FARM_RECORD_BYTES) // Digimon block
        return main
    }

    private fun mainToFarm(main: ByteArray): ByteArray {
        require(main.size == CyberSleuthLayout.RECORD_BYTES) { "Not a Cyber Sleuth main record" }
        val farm = ByteArray(CyberSleuthLayout.FARM_RECORD_BYTES)
        main.copyInto(farm, 0, 0, CyberSleuthLayout.DIGIMON_OFFSET_MAIN)
        // farm +0x0C stays zero (the extra third opaque word)
        main.copyInto(farm, CyberSleuthLayout.DIGIMON_OFFSET_FARM,
            CyberSleuthLayout.DIGIMON_OFFSET_MAIN, CyberSleuthLayout.RECORD_BYTES)
        return farm
    }

    private fun readStoredName(raw: ByteArray): String {
        val digimon = if (raw.size == CyberSleuthLayout.FARM_RECORD_BYTES) CyberSleuthLayout.DIGIMON_OFFSET_FARM
        else CyberSleuthLayout.DIGIMON_OFFSET_MAIN
        val start = digimon + CyberSleuthLayout.D_NAME
        var end = start
        val limit = start + CyberSleuthLayout.NAME_BYTES
        while (end < limit && raw[end].toInt() != 0) end++
        return String(raw, start, end - start, Charsets.US_ASCII)
    }

    // ── helpers ─────────────────────────────────────────────────────────

    private fun kindOf(container: SaveContainer): CyberSleuthSlotKind = when (container) {
        SaveContainer.PARTY -> CyberSleuthSlotKind.PARTY
        SaveContainer.BANK -> CyberSleuthSlotKind.BANK
        SaveContainer.FARM -> CyberSleuthSlotKind.FARM
        else -> throw IllegalArgumentException("Cyber Sleuth insertion supports party, bank and farm only")
    }

    private fun decodeNativeRecord(encoded: String?): ByteArray? {
        if (encoded == null || encoded.length > 4096) return null
        return try {
            Base64.getDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun encodeChecked(editedPlain: ByteArray, platform: CyberSleuthPlatform): ByteArray {
        val candidate = CyberSleuthContainer.encode(editedPlain, platform)
        check(candidate.size == platform.fileBytes) { "A Cyber Sleuth edit must not change the file length" }
        return candidate
    }

    private fun revision(bytes: ByteArray): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
        val digits = "0123456789abcdef"
        return String(CharArray(hash.size * 2) { index ->
            val value = hash[index / 2].toInt() and 255
            digits[if (index % 2 == 0) value ushr 4 else value and 15]
        })
    }
}
