package com.tamerslab.gamesave

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/** Which on-disk container shape one Time Stranger save uses. The decrypted image is identical. */
enum class TimeStrangerContainerType { PC_AES_ECB, SWITCH_LZ4 }

internal data class DecodedTimeStrangerSave(
    val plain: ByteArray,
    val container: TimeStrangerContainerType,
)

/**
 * Deterministic container codec for the Time Stranger document.
 *
 * PC (Steam): the whole 3,098,176-byte file is AES-128-ECB ciphertext of a 1,024-byte header plus
 * a 3,097,152-byte payload. Switch: the 1,024-byte header is plaintext followed by the same
 * payload as one raw LZ4 block. Both platforms therefore share one decrypted layout; no field is
 * remapped between them. The codec writes no files and edits no fields.
 */
internal object TimeStrangerContainer {
    // Public file-format constant, not an account credential or application secret.
    private val key = SecretKeySpec("3962776754555883".toByteArray(Charsets.US_ASCII), "AES")
    private fun cipher(mode: Int) = Cipher.getInstance("AES/ECB/NoPadding").apply { init(mode, key) }

    const val HEADER_BYTES = 0x400
    const val PAYLOAD_BYTES = 0x2F4240
    const val FILE_BYTES = HEADER_BYTES + PAYLOAD_BYTES

    private val HEADER = Regex("^[0-9]{1,3},\\s*3097152,")

    fun decode(bytes: ByteArray): ByteArray = decodeDetected(bytes).plain

    fun decodeDetected(bytes: ByteArray): DecodedTimeStrangerSave {
        if (bytes.size == FILE_BYTES) {
            val plain = try { decryptPc(bytes) } catch (_: Exception) {
                throw SaveReadException(SaveReadFailure.INVALID_CONTAINER)
            }
            if (headerMatches(plain)) return DecodedTimeStrangerSave(plain, TimeStrangerContainerType.PC_AES_ECB)
            plain.fill(0)
            throw SaveReadException(SaveReadFailure.UNRECOGNIZED_LAYOUT)
        }
        if (bytes.size > HEADER_BYTES && headerMatches(bytes)) {
            val payload = ByteArray(PAYLOAD_BYTES)
            val decoded = try { Lz4Block.decode(bytes, HEADER_BYTES, bytes.size - HEADER_BYTES, payload) }
            catch (_: RuntimeException) { throw SaveReadException(SaveReadFailure.INVALID_CONTAINER) }
            if (decoded != PAYLOAD_BYTES) {
                payload.fill(0)
                throw SaveReadException(SaveReadFailure.INVALID_CONTAINER)
            }
            val plain = ByteArray(FILE_BYTES)
            bytes.copyInto(plain, 0, 0, HEADER_BYTES)
            payload.copyInto(plain, HEADER_BYTES)
            payload.fill(0)
            return DecodedTimeStrangerSave(plain, TimeStrangerContainerType.SWITCH_LZ4)
        }
        throw SaveReadException(SaveReadFailure.UNSUPPORTED_FORMAT)
    }

    /** Re-encodes a decrypted image into the container the caller picked. */
    fun encode(plain: ByteArray, container: TimeStrangerContainerType): ByteArray {
        require(plain.size == FILE_BYTES) { "Time Stranger plain image is exactly 3,098,176 bytes" }
        return when (container) {
            TimeStrangerContainerType.PC_AES_ECB -> encryptPc(plain)
            TimeStrangerContainerType.SWITCH_LZ4 -> {
                val payload = plain.copyOfRange(HEADER_BYTES, FILE_BYTES)
                val compressed = try { Lz4Block.encode(payload) } finally { payload.fill(0) }
                try {
                    Lz4Block.requireDecodesTo(compressed, PAYLOAD_BYTES)
                    val out = ByteArray(HEADER_BYTES + compressed.size)
                    plain.copyInto(out, 0, 0, HEADER_BYTES)
                    compressed.copyInto(out, HEADER_BYTES)
                    out
                } finally { compressed.fill(0) }
            }
        }
    }

    /** Historic PC default kept for the existing edit paths and tests. */
    fun encode(plain: ByteArray): ByteArray = encode(plain, TimeStrangerContainerType.PC_AES_ECB)

    fun typeOf(bytes: ByteArray): TimeStrangerContainerType = decodeDetected(bytes).let { decoded ->
        try { decoded.container } finally { decoded.plain.fill(0) }
    }

    fun encryptPc(plain: ByteArray): ByteArray = cipher(Cipher.ENCRYPT_MODE).doFinal(plain)

    fun decryptPc(bytes: ByteArray): ByteArray = cipher(Cipher.DECRYPT_MODE).doFinal(bytes)

    fun headerMatches(plain: ByteArray): Boolean {
        if (plain.size < HEADER_BYTES) return false
        val length = plain.indexOf(0.toByte()).takeIf { it in 1..HEADER_BYTES } ?: 128
        return HEADER.containsMatchIn(String(plain, 0, length.coerceAtMost(128), Charsets.UTF_8))
    }
}

/** Independently implemented, read-only layout reader. See FORMAT_RESEARCH.md for evidence and limits. */
class TimeStrangerSaveReader : GameSaveReader {
    override val gameId = GAME_ID
    override val maxInputBytes = TimeStrangerContainer.FILE_BYTES + 64 * 1024

    override fun read(bytes: ByteArray): SaveObservation {
        if (!acceptsLength(bytes.size)) throw SaveReadException(SaveReadFailure.UNSUPPORTED_FORMAT)
        val decoded = TimeStrangerContainer.decodeDetected(bytes)
        val plain = decoded.plain
        try {
            if (!TimeStrangerContainer.headerMatches(plain)) {
                throw SaveReadException(SaveReadFailure.INVALID_CONTAINER)
            }
            val records = mutableListOf<ObservedDigimon>()
            records += readMainRoster(plain)
            records += readFarm(plain)
            // A creation hash is identity evidence, not a guaranteed binding; repeated evidence is
            // reported as a research note and never removes a record from the roster.
            val duplicates = records.filter { it.identityCandidate != 0L }
                .groupingBy { it.identityCandidate }.eachCount().filterValues { it > 1 }.keys
            val finalRecords = records.map { record ->
                if (record.identityCandidate in duplicates)
                    record.copy(issues = record.issues + RecordIssue.DUPLICATE_IDENTITY) else record
            }
            return SaveObservation(GAME_ID, PROFILE, CODEC_VERSION, revision(bytes), finalRecords,
                listOf(ObservationNotice.SPECIES_MAPPING_PENDING, ObservationNotice.FARM_RESEARCH_PENDING,
                    ObservationNotice.IDENTITY_RESEARCH_PENDING),
                SaveCapabilities(canImportSnapshot = true, provisionalSnapshotCopy = true))
        } finally { plain.fill(0) }
    }

    override fun acceptsLength(length: Int): Boolean =
        length == TimeStrangerContainer.FILE_BYTES ||
            (length > TimeStrangerContainer.HEADER_BYTES && length <= maxInputBytes)

    /** The party/bank window: 2 sentinels, 6 party positions, then the compacting box list. */
    private fun readMainRoster(plain: ByteArray): List<ObservedDigimon> {
        val base = firstRecordBase(plain, MAIN_START, MAIN_END, MAIN_STRIDE) ?: return emptyList()
        val records = mutableListOf<ObservedDigimon>()
        var boundarySeen = false
        var slot = 0
        var offset = base
        while (offset + MAIN_STRIDE <= MAIN_END) {
            val record = parseRecord(plain, offset, MAIN_STRIDE, farm = false, slot = slot, boundarySeen = boundarySeen)
            if (slot >= PARTY_WINDOW && record?.active == false && !boundarySeen) boundarySeen = true
            if (record != null) records += record.record
            slot++
            offset += MAIN_STRIDE
        }
        return records
    }

    private fun readFarm(plain: ByteArray): List<ObservedDigimon> {
        val base = firstRecordBase(plain, FARM_START, FARM_END, FARM_STRIDE) ?: return emptyList()
        val records = mutableListOf<ObservedDigimon>()
        var foundActive = false
        var slot = 0
        var offset = base
        while (offset + FARM_STRIDE <= FARM_END) {
            val record = parseRecord(plain, offset, FARM_STRIDE, farm = true, slot = slot, boundarySeen = false)
            if (record != null) {
                if (record.active) foundActive = true
                if (foundActive) records += record.record
            }
            slot++
            offset += FARM_STRIDE
        }
        return records
    }

    /** The first plausible record phase inside a region; saves may start earlier than the phase. */
    private fun firstRecordBase(plain: ByteArray, start: Int, end: Int, stride: Int): Int? =
        TimeStrangerRosterScan.recordBase(plain, start, end, stride)

    private class ParsedRecord(val record: ObservedDigimon, val active: Boolean)

    private fun parseRecord(plain: ByteArray, offset: Int, stride: Int, farm: Boolean, slot: Int,
        boundarySeen: Boolean): ParsedRecord? {
        val nameOffset = offset + 4
        if (offset < 0 || nameOffset + 0x154 > plain.size) return null
        val species = u32(plain, offset)
        if (species == 0L) return null
        if (u32(plain, nameOffset + 0x104) != species) return null
        val level = u32(plain, nameOffset + 0x60).toInt()
        if (level !in 1..99) return null
        val nameEnd = (nameOffset until nameOffset + 32).firstOrNull { plain[it] == 0.toByte() } ?: return null
        if (nameEnd == nameOffset) return null
        val name = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(plain, nameOffset, nameEnd - nameOffset)).toString()
        } catch (_: java.nio.charset.CharacterCodingException) { return null }
        if (name.any { it.isISOControl() }) return null
        val personality = plain[nameOffset + 0xEE].toInt() and 255
        if (personality !in 1..16) return null
        val active = u32(plain, nameOffset + 0x140) == 1L
        val creationHash = if (farm) u32(plain, nameOffset + 0x150) else u32(plain, nameOffset + 0x148)
        val farmSlot = if (farm) u32(plain, nameOffset + 0x148).toInt() else 0
        val partyFlag = if (!farm) u32(plain, nameOffset + 0x11C) == 1L else false
        val white = IntArray(7) { u32(plain, nameOffset + 0x74 + it * 4).toInt() }
        val farmStats = IntArray(7) { u32(plain, nameOffset + 0x90 + it * 4).toInt() / 10 }
        val blue = IntArray(7) { u32(plain, nameOffset + 0xAC + it * 4).toInt() }
        val base = TimeStrangerGameData.load().baseStats(species) ?: IntArray(7)
        val total = IntArray(7) { base[it] + white[it] + farmStats[it] + blue[it] }
        val curHp = u32(plain, nameOffset + 0x6C).toInt()
        val curSp = u32(plain, nameOffset + 0x70).toInt()
        val talentRaw = u32(plain, nameOffset + 0x100)
        val bondRaw = Float.fromBits(u32(plain, nameOffset + 0x13C).toInt())
        val exp = u32(plain, nameOffset + 0x64)
        val evolution = (0 until 5).map { u32(plain, nameOffset + 0x108 + it * 4) }
            .filter { it in 1L..100000L }
        val container = when {
            farm -> SaveContainer.FARM
            partyFlag || (slot in 0 until PARTY_WINDOW) -> SaveContainer.PARTY
            else -> SaveContainer.BANK
        }
        val issues = buildList {
            if (!active) add(if (boundarySeen) RecordIssue.INACTIVE_TAIL else RecordIssue.INACTIVE_BOUNDARY)
            if (creationHash == 0L) add(RecordIssue.MISSING_IDENTITY)
            if (farm) add(RecordIssue.FARM_OWNERSHIP_UNVERIFIED)
        }
        val position = if (farm) farmSlot.takeIf { it > 0 } ?: (slot + 1)
            else if (container == SaveContainer.PARTY) (slot - 1).coerceAtLeast(1) else slot + 1
        val recordBase64 = Base64.getEncoder().encodeToString(plain.copyOfRange(offset, offset + stride))
        return ParsedRecord(
            ObservedDigimon(
                recordKey = "${if (farm) "farm" else "main"}:$offset",
                container = container,
                position = position,
                nativeSpeciesId = species,
                storedName = name,
                level = level,
                personalityId = personality,
                identityCandidate = creationHash,
                issues = issues,
                totalExp = exp,
                talentRaw = talentRaw,
                bondRaw = bondRaw.takeIf { it.isFinite() },
                previousSpeciesIds = evolution,
                nativeRecordBase64 = recordBase64,
                nativeIdentity = creationHash.takeIf { it >= 0x100 }?.let { "ts-hash:$it" },
                nativeParameters = NativeStatParameters(
                    hp = curHp,
                    maxHp = total[0],
                    mp = curSp,
                    maxMp = total[1],
                    attack = total[2],
                    defense = total[3],
                    spirit = total[5],
                    speed = total[6],
                    aptitude = (talentRaw / 1000).toInt(),
                    expCounters = listOf(exp),
                    saveBlock = 1,
                    saveSequence = null,
                ),
            ),
            active,
        )
    }

    private fun u32(bytes: ByteArray, offset: Int): Long =
        (0 until 4).fold(0L) { value, index -> value or ((bytes[offset + index].toLong() and 255) shl (index * 8)) }

    companion object {
        const val GAME_ID = "digimon_story_time_stranger_pc"
        const val PROFILE = "time-stranger-pc-strided-v1"
        const val CODEC_VERSION = 1
        const val FILE_BYTES = TimeStrangerContainer.FILE_BYTES
        const val PAYLOAD_BYTES = TimeStrangerContainer.PAYLOAD_BYTES
        const val HEADER_BYTES = TimeStrangerContainer.HEADER_BYTES

        internal const val MAIN_START = 0x1000
        internal const val MAIN_END = 0x53000
        internal const val MAIN_STRIDE = 0x150
        internal const val FARM_START = 0x53000
        internal const val FARM_END = 0x5C000
        internal const val FARM_STRIDE = 0x158
        internal const val PARTY_WINDOW = 8
        internal const val RECORD_COUNT = (MAIN_END - MAIN_START) / MAIN_STRIDE
    }
}

/** Record-region phase detection shared by the reader and the editor. */
internal object TimeStrangerRosterScan {
    /** The record base phase for one roster region, or null when the region has no records yet. */
    fun recordBase(plain: ByteArray, start: Int, end: Int, stride: Int): Int? {
        val first = (start until minOf(start + stride * 10, end) step 4).firstOrNull { offset ->
            plausibleRecord(plain, offset, stride)
        } ?: return null
        return start + (first - start) % stride
    }

    private fun plausibleRecord(plain: ByteArray, offset: Int, stride: Int): Boolean {
        if (offset < 0 || offset + stride > plain.size) return false
        fun u32(at: Int): Long = (0 until 4).fold(0L) { value, index ->
            value or ((plain[at + index].toLong() and 255) shl (index * 8))
        }
        val species = u32(offset)
        if (species == 0L) return false
        val nameOffset = offset + 4
        if (nameOffset + 0x14C > plain.size) return false
        if (u32(nameOffset + 0x104) != species) return false
        val level = u32(nameOffset + 0x60).toInt()
        if (level !in 1..99) return false
        val nameEnd = (nameOffset until nameOffset + 32).firstOrNull { plain[it] == 0.toByte() } ?: return false
        return nameEnd != nameOffset
    }
}