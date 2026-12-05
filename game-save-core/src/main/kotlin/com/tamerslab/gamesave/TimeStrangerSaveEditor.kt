package com.tamerslab.gamesave

import java.security.MessageDigest
import java.util.Base64
import kotlin.random.Random

/**
 * A revision-bound Time Stranger edit. The editor never writes a file: it returns the edited
 * container bytes and keeps the original container bytes for a byte-exact undo.
 */
class TimeStrangerPendingEdit internal constructor(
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

/** Creates one Time Stranger record at a chosen level from the game's own species data. */
object TimeStrangerRecordFactory {
    const val RECORD_BYTES = 0x150

    /**
     * A brand-new record in the shape the game writes for a captured Digimon.
     * [totals] (game stat order hp, sp, atk, def, int, spi, spd) lets a transfer carry the
     * story-domain stats; when omitted the species' own growth is used.
     */
    fun create(speciesId: Long, name: String, level: Int, personalityId: Int,
        totals: IntArray? = null, expTotal: Long? = null, random: Random = Random.Default): ByteArray {
        val data = TimeStrangerGameData.load()
        val species = requireNotNull(data.species(speciesId)) { "Unknown Time Stranger species $speciesId" }
        require(level in 1..99) { "Level must be 1..99" }
        require(personalityId in 1..16) { "Personality must be 1..16" }
        val growth = data.growthForLevel(speciesId, level)
        val white = IntArray(7) { index ->
            if (totals != null) (totals[index] - species.baseStats[index]).coerceAtLeast(0) else growth[index]
        }
        val record = ByteArray(RECORD_BYTES)
        fun put32(at: Int, value: Long) { repeat(4) { record[at + it] = (value ushr (it * 8)).toByte() } }
        fun put16(at: Int, value: Int) { put32(at, value.toLong() and 0xFFFF) }
        fun putName(text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val usable = if (bytes.size <= 31) bytes else bytes.copyOf(31).toString(Charsets.UTF_8).toByteArray(Charsets.UTF_8)
            usable.copyInto(record, 0x004)
        }
        put32(0x000, speciesId)
        putName(name.ifBlank { species.name })
        record[0x0D0] = 2
        put32(0x064, level.toLong())
        put32(0x068, (expTotal ?: data.expForLevel(speciesId, level)).coerceAtLeast(0L))
        val currentHp = totals?.get(0) ?: (species.baseStats[0] + white[0])
        val currentSp = totals?.get(1) ?: (species.baseStats[1] + white[1])
        put32(0x070, currentHp.toLong())
        put32(0x074, currentSp.toLong())
        for (i in 0 until 7) put32(0x078 + i * 4, white[i].toLong())
        put32(0x0F0, (personalityId shl 16).toLong())
        record[0x0F2] = personalityId.toByte()
        put32(0x0F4, 0x7F)
        put32(0x0FC, 1)
        put32(0x104, (level.coerceAtLeast(50).toLong() * 1000))
        put32(0x108, speciesId)
        put32(0x120, 0)
        val hash = newHash(random)
        put32(0x144, 1)
        put32(0x148, 0)
        put32(0x14C, hash)
        put32(0x140, 100f.toRawBits().toLong())
        return record
    }

    /**
     * A record for a species the shipped retail table does not know (a save mod added it): the
     * caller supplies the level, display name and the app's final totals. The game's own base and
     * growth tables define the rest at runtime, so this record carries the totals as white growth
     * (best effort; a mod with custom base stats may display a different total) and a curve EXP of
     * zero, which the game accepts for a fresh capture. Personality, talent, bond, active flag and
     * creation hash are written exactly like [create].
     */
    fun createModded(speciesId: Long, name: String, level: Int, personalityId: Int,
        totals: IntArray? = null, random: Random = Random.Default): ByteArray {
        require(speciesId in 1L..100_000L) { "A modded species id must be 1..100000" }
        require(level in 1..99) { "Level must be 1..99" }
        require(personalityId in 1..16) { "Personality must be 1..16" }
        val record = ByteArray(RECORD_BYTES)
        fun put32(at: Int, value: Long) { repeat(4) { record[at + it] = (value ushr (it * 8)).toByte() } }
        fun putName(text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val usable = if (bytes.size <= 31) bytes else bytes.copyOf(31)
            usable.copyInto(record, 0x004)
        }
        put32(0x000, speciesId)
        putName(name.ifBlank { "Mod $speciesId" })
        record[0x0D0] = 2
        put32(0x064, level.toLong())
        put32(0x068, 0L)
        val shapes = totals ?: IntArray(7)
        val currentHp = shapes.getOrNull(0)?.coerceAtLeast(1) ?: 1
        val currentSp = shapes.getOrNull(1)?.coerceAtLeast(0) ?: 0
        put32(0x070, currentHp.toLong())
        put32(0x074, currentSp.toLong())
        for (index in 0 until 7) put32(0x078 + index * 4, (shapes.getOrNull(index) ?: 0).coerceAtLeast(0).toLong())
        put32(0x0F0, (personalityId shl 16).toLong())
        record[0x0F2] = personalityId.toByte()
        put32(0x0F4, 0x7F)
        put32(0x0FC, 1)
        put32(0x104, (level.coerceAtLeast(50).toLong() * 1000))
        put32(0x108, speciesId)
        put32(0x120, 0)
        put32(0x140, 100f.toRawBits().toLong())
        put32(0x144, 1)
        put32(0x148, 0)
        put32(0x14C, newHash(random))
        return record
    }

    fun newHash(random: Random): Long {
        while (true) {
            val value = random.nextLong(0x1000L, 0x1_0000_0000L)
            if (value != 0L) return value
        }
    }
}

/**
 * Native editor for Digimon Story: Time Stranger saves on PC (AES container) and Switch
 * (header + LZ4 block container). Editing always re-encodes the same container the source used.
 *
 * Record creation and deletion are structural only: the format has no checksum, but in-game
 * acceptance of a created or deleted record has not been reported by any public tool. Callers
 * present them as experimental.
 */
object TimeStrangerSaveEditor : NativeSaveEditor {
    override val gameId: String = TimeStrangerSaveReader.GAME_ID
    override val formatProfile: String = TimeStrangerSaveReader.PROFILE
    override val codecVersion: Int = TimeStrangerSaveReader.CODEC_VERSION
    override val partyVisibleCap: Int = 6

    private const val MAIN_START = TimeStrangerSaveReader.MAIN_START
    private const val MAIN_END = TimeStrangerSaveReader.MAIN_END
    private const val MAIN_STRIDE = TimeStrangerSaveReader.MAIN_STRIDE
    private const val FARM_START = TimeStrangerSaveReader.FARM_START
    private const val FARM_END = TimeStrangerSaveReader.FARM_END
    private const val FARM_STRIDE = TimeStrangerSaveReader.FARM_STRIDE
    private const val PARTY_WINDOW = TimeStrangerSaveReader.PARTY_WINDOW
    private const val ACTIVE = 0x144
    private const val PARTY_FLAG = 0x120
    private const val SPECIES = 0x000
    private const val SPECIES_COPY = 0x108
    private const val LEVEL = 0x064
    private const val CREATION_HASH = 0x14C
    private const val TALENT_ACC = 0x100
    private const val NAME = 0x004
    /** Save-wide `AN\x01` identity stamp block (record+0x24..0x64), shared by every captured record. */
    private const val UUID_BLOCK_START = 0x024
    private const val UUID_BLOCK_END = 0x064

    override fun read(bytes: ByteArray): SaveObservation = TimeStrangerSaveReader().read(bytes)

    override fun supportsContainer(container: SaveContainer): Boolean =
        container == SaveContainer.PARTY || container == SaveContainer.BANK

    override fun supportsRemoval(record: ObservedDigimon): Boolean =
        record.nativeIdentity != null &&
            record.container in setOf(SaveContainer.PARTY, SaveContainer.BANK, SaveContainer.FARM) &&
            record.issues.none { it == RecordIssue.INACTIVE_BOUNDARY || it == RecordIssue.INACTIVE_TAIL }

    override fun removeRecord(source: ByteArray, observedRevision: String, recordKey: String): NativeSavePendingEdit {
        val decoded = TimeStrangerContainer.decodeDetected(source)
        val plain = decoded.plain
        try {
            if (revision(source) != observedRevision) throw IllegalArgumentException("Source changed; read it again before planning a move")
            val observation = TimeStrangerSaveReader().read(source)
            val record = observation.records.singleOrNull { it.recordKey == recordKey }
                ?: throw IllegalArgumentException("No such native record")
            require(supportsRemoval(record)) { "This record cannot move" }
            val edited = plain.copyOf()
            when (record.container) {
                SaveContainer.PARTY -> clearStride(edited, parseOffset(record.recordKey), MAIN_STRIDE)
                SaveContainer.BANK -> removeBankRecord(edited, parseOffset(record.recordKey))
                SaveContainer.FARM -> removeFarmRecord(edited, parseOffset(record.recordKey))
                else -> throw IllegalArgumentException("Unsupported Time Stranger container")
            }
            val candidate = encodeChecked(edited, decoded.container, source)
            verify(candidate, record.nativeIdentity, removed = true)
            return TimeStrangerPendingEdit(observedRevision, revision(candidate), recordKey,
                record.nativeIdentity, source.copyOf(), candidate)
        } finally { plain.fill(0) }
    }

    override fun insertRetained(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?): NativeSavePendingEdit = insert(destination, observedRevision, recordBase64, container, adjustIdentity = false)

    override fun insertGenerated(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?): NativeSavePendingEdit = insert(destination, observedRevision, recordBase64, container, adjustIdentity = true)

    private fun insert(source: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?, adjustIdentity: Boolean): NativeSavePendingEdit {
        val decoded = TimeStrangerContainer.decodeDetected(source)
        val plain = decoded.plain
        try {
            if (revision(source) != observedRevision) throw IllegalArgumentException("Destination changed; read it again")
            val requested = container ?: SaveContainer.BANK
            require(supportsContainer(requested)) { "Time Stranger insertion supports party and bank only" }
            val observation = TimeStrangerSaveReader().read(source)
            val recordBytes = normalizeToMain(Base64.getDecoder().decode(recordBase64))
            require(recordBytes.size == MAIN_STRIDE) { "A Time Stranger record is exactly 0x150 bytes" }
            validateRecord(recordBytes, observation)
            val edited = plain.copyOf()
            val newHash = if (adjustIdentity) TimeStrangerRecordFactory.newHash(Random.Default)
                else readU32(recordBytes, CREATION_HASH)
            val writeBytes = recordBytes.copyOf()
            putU32(writeBytes, CREATION_HASH, newHash)
            putU32(writeBytes, ACTIVE, 1)
            putU32(writeBytes, PARTY_FLAG, if (requested == SaveContainer.PARTY) 1 else 0)
            stampPerDigimonIdentity(writeBytes, observation, requested)
            val offset = when (requested) {
                SaveContainer.PARTY -> insertParty(edited, writeBytes, observation)
                else -> insertBank(edited, writeBytes)
            }
            // The talent accumulator must be unique per species; give it max + 1.
            val species = readU32(writeBytes, SPECIES)
            putU32(edited, offset + TALENT_ACC, maxTalentAcc(observation, species) + 1)
            val candidate = encodeChecked(edited, decoded.container, source)
            val identity = "ts-hash:$newHash"
            verify(candidate, identity, removed = false)
            val recordKey = "main:$offset"
            return TimeStrangerPendingEdit(observedRevision, revision(candidate), recordKey, identity,
                source.copyOf(), candidate)
        } finally { plain.fill(0) }
    }

    override fun replaceRetained(destination: ByteArray, observedRevision: String, recordBase64: String): NativeSavePendingEdit {
        val decoded = TimeStrangerContainer.decodeDetected(destination)
        val plain = decoded.plain
        try {
            if (revision(destination) != observedRevision) throw IllegalArgumentException("Destination changed; read it again")
            val observation = TimeStrangerSaveReader().read(destination)
            val rawRecord = Base64.getDecoder().decode(recordBase64)
            val hash = when (rawRecord.size) {
                0x150 -> readU32(rawRecord, 0x14C)
                0x158 -> readU32(rawRecord, 0x154)
                else -> throw IllegalArgumentException("A Time Stranger record is 0x150 (main) or 0x158 (farm) bytes")
            }
            val existing = observation.records.singleOrNull { it.identityCandidate == hash }
                ?: throw IllegalArgumentException("The destination does not own this record identity")
            val recordBytes = if (existing.container == SaveContainer.FARM) {
                require(rawRecord.size == 0x158) { "A farm record replacement must be 0x158 bytes" }
                rawRecord
            } else normalizeToMain(rawRecord)
            val stride = if (existing.container == SaveContainer.FARM) FARM_STRIDE else MAIN_STRIDE
            require(recordBytes.size == stride) { "The replacement record has the wrong native size" }
            validateRecord(recordBytes, observation)
            val offset = parseOffset(existing.recordKey)
            val edited = plain.copyOf()
            recordBytes.copyInto(edited, offset)
            putU32(edited, offset + ACTIVE, 1)
            putU32(edited, offset + PARTY_FLAG, if (existing.container == SaveContainer.PARTY) 1 else 0)
            val candidate = encodeChecked(edited, decoded.container, destination)
            verify(candidate, existing.nativeIdentity, removed = false)
            return TimeStrangerPendingEdit(observedRevision, revision(candidate), existing.recordKey,
                existing.nativeIdentity, destination.copyOf(), candidate)
        } finally { plain.fill(0) }
    }

    override fun admitToParty(source: ByteArray, observedRevision: String, recordKey: String): NativeSavePendingEdit =
        throw UnsupportedOperationException("Time Stranger party admission is not implemented")

    override fun restore(candidate: ByteArray, edit: NativeSavePendingEdit): ByteArray {
        val tsEdit = edit as? TimeStrangerPendingEdit
            ?: throw IllegalArgumentException("Edit does not belong to the Time Stranger layout")
        require(revision(candidate) == tsEdit.candidateRevision) { "Candidate changed; an old undo cannot be applied" }
        return tsEdit.originalBytes()
    }

    // ── placement / compaction ──────────────────────────────────────────

    /**
     * The game stores a per-Digimon identity stamp in the 64-byte block at record+0x24..0x64
     * (`AN\x01` + 17 per-Digimon bytes + the save-wide tail shared by every roster entry). Every
     * captured record carries it; a created record whose block is all zeroes is present in the box
     * array but the game's configuration screen renders it blank. Copy the save-wide tail from a
     * real record and give the record its own random middle, exactly like the reference editor.
     */
    private fun stampPerDigimonIdentity(record: ByteArray, observation: SaveObservation,
        requested: SaveContainer) {
        val template = (observation.records.filter { it.container == requested }
            .ifEmpty { observation.records })
            .firstOrNull { it.nativeRecordBase64 != null } ?: return
        val raw = runCatching { Base64.getDecoder().decode(template.nativeRecordBase64) }.getOrNull() ?: return
        val main = runCatching { normalizeToMain(raw) }.getOrNull() ?: return
        main.copyInto(record, UUID_BLOCK_START, UUID_BLOCK_START, UUID_BLOCK_END)
        record[UUID_BLOCK_START] = 0x41 // 'A'
        record[UUID_BLOCK_START + 1] = 0x4E // 'N'
        record[UUID_BLOCK_START + 2] = 0x01
        for (index in 3 until 20) record[UUID_BLOCK_START + index] = Random.nextInt(256).toByte()
    }

    private fun insertParty(plain: ByteArray, record: ByteArray, observation: SaveObservation): Int {
        val base = mainBase(plain)
        val occupied = observation.records.filter { it.container == SaveContainer.PARTY }
            .mapNotNull { recordSlot("main", it.recordKey) }.toSet()
        for (slot in 2 until PARTY_WINDOW) {
            val offset = base + slot * MAIN_STRIDE
            if (offset in occupied) continue
            record.copyInto(plain, offset)
            putU32(plain, offset + ACTIVE, 1)
            putU32(plain, offset + PARTY_FLAG, 1)
            return offset
        }
        throw IllegalArgumentException("The Time Stranger party is full (six slots)")
    }

    private fun insertBank(plain: ByteArray, record: ByteArray): Int {
        val base = mainBase(plain)
        val boundary = firstInactiveSlot(plain, base + PARTY_WINDOW * MAIN_STRIDE, MAIN_END, MAIN_STRIDE)
            ?: throw IllegalArgumentException("The Time Stranger box is full")
        plain.fill(0, boundary, boundary + MAIN_STRIDE)
        record.copyInto(plain, boundary)
        putU32(plain, boundary + ACTIVE, 1)
        putU32(plain, boundary + PARTY_FLAG, 0)
        return boundary
    }

    private fun removeBankRecord(plain: ByteArray, offset: Int) {
        val base = mainBase(plain)
        if (offset !in base until MAIN_END) throw IllegalArgumentException("Not a main roster record")
        compactRegion(plain, offset, base, MAIN_END, MAIN_STRIDE)
    }

    private fun removeFarmRecord(plain: ByteArray, offset: Int) {
        val base = farmBase(plain)
        if (offset !in base until FARM_END) throw IllegalArgumentException("Not a farm record")
        compactRegion(plain, offset, base, FARM_END, FARM_STRIDE)
        // Renumber farm positions so the island order stays sequential.
        var position = 1
        var cursor = base
        while (cursor + FARM_STRIDE <= FARM_END) {
            if (readU32(plain, cursor + ACTIVE) == 1L && readU32(plain, cursor + SPECIES) != 0L) {
                putU32(plain, cursor + 0x14C, position.toLong())
                position++
            }
            cursor += FARM_STRIDE
        }
    }

    /** Native compaction: pull later active records up one stride and clear the freed tail. */
    private fun compactRegion(plain: ByteArray, offset: Int, regionStart: Int, regionEnd: Int, stride: Int) {
        var cursor = offset
        while (cursor + stride * 2 <= regionEnd && readU32(plain, cursor + stride + ACTIVE) == 1L) {
            plain.copyInto(plain, cursor, cursor + stride, cursor + stride * 2)
            cursor += stride
        }
        clearStride(plain, cursor, stride)
    }

    private fun clearStride(plain: ByteArray, offset: Int, stride: Int) {
        plain.fill(0, offset, offset + stride)
    }

    private fun firstInactiveSlot(plain: ByteArray, start: Int, end: Int, stride: Int): Int? {
        var cursor = start
        while (cursor + stride <= end) {
            if (readU32(plain, cursor + ACTIVE) != 1L) return cursor
            cursor += stride
        }
        return null
    }

    private fun mainBase(plain: ByteArray): Int =
        TimeStrangerRosterScan.recordBase(plain, MAIN_START, MAIN_END, MAIN_STRIDE) ?: MAIN_START

    private fun farmBase(plain: ByteArray): Int =
        TimeStrangerRosterScan.recordBase(plain, FARM_START, FARM_END, FARM_STRIDE) ?: FARM_START

    private fun maxTalentAcc(observation: SaveObservation, species: Long): Long =
        observation.records.filter { it.nativeSpeciesId == species }
            .maxOfOrNull { readU32(Base64.getDecoder().decode(it.nativeRecordBase64), TALENT_ACC) } ?: 0L

    private fun validateRecord(record: ByteArray, observation: SaveObservation) {
        val species = readU32(record, SPECIES)
        require(species in 1L..100000L) { "The record has no valid species" }
        require(readU32(record, SPECIES_COPY) == species) { "The record species copy does not match" }
        val level = readU32(record, LEVEL)
        require(level in 1L..99L) { "The record level is outside 1..99" }
        val nameEnd = (NAME until NAME + 32).firstOrNull { record[it] == 0.toByte() }
            ?: throw IllegalArgumentException("The record name has no terminator")
        require(nameEnd > NAME) { "The record has no name" }
    }

    /** Farm records carry 8 extra bytes before the identity tail; a main-slot insert uses the 0x150 shape. */
    private fun normalizeToMain(record: ByteArray): ByteArray {
        if (record.size == MAIN_STRIDE) return record.copyOf()
        require(record.size == FARM_STRIDE) { "A Time Stranger record is 0x150 (main) or 0x158 (farm) bytes" }
        val main = ByteArray(MAIN_STRIDE)
        record.copyInto(main, 0, 0, 0x148)
        main.put32(0x148, 0)
        main.put32(0x14C, readU32(record, 0x154))
        return main
    }

    private fun ByteArray.put32(offset: Int, value: Long) { putU32(this, offset, value) }

    private fun encodeChecked(editedPlain: ByteArray, container: TimeStrangerContainerType, source: ByteArray): ByteArray {
        val candidate = TimeStrangerContainer.encode(editedPlain, container)
        // Re-read the candidate through the normal reader before the caller persists it.
        TimeStrangerSaveReader().read(candidate)
        return candidate
    }

    private fun verify(candidate: ByteArray, identity: String?, removed: Boolean) {
        val reread = TimeStrangerSaveReader().read(candidate)
        if (identity != null) {
            val present = reread.records.any { it.nativeIdentity == identity }
            check(if (removed) !present else present) {
                if (removed) "Removal left the Time Stranger record in place" else "Insertion did not read back in the save"
            }
        }
    }

    private fun parseOffset(recordKey: String): Int =
        recordKey.substringAfter(':').toIntOrNull() ?: throw IllegalArgumentException("Invalid record key")

    private fun recordSlot(prefix: String, recordKey: String): Int? =
        if (recordKey.startsWith("$prefix:")) recordKey.substringAfter(':').toIntOrNull() else null

    private fun readU32(bytes: ByteArray, offset: Int): Long =
        (0 until 4).fold(0L) { value, index -> value or ((bytes[offset + index].toLong() and 255) shl (index * 8)) }

    private fun putU32(bytes: ByteArray, offset: Int, value: Long) {
        repeat(4) { bytes[offset + it] = (value ushr (it * 8)).toByte() }
    }

    private fun revision(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
