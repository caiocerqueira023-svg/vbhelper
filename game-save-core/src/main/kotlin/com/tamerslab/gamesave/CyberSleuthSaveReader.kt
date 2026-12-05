package com.tamerslab.gamesave

import java.util.Base64

/** Which packaging one Cyber Sleuth Complete Edition save file uses. The decrypted layout is identical. */
internal enum class CyberSleuthPlatform(val fileBytes: Int, val storyStride: Int) {
    /** PC (Steam) `000N.bin`: 843 568 bytes, byte-obfuscated with `@Lilimon` (SPEC §3). */
    PC(843568, 0x61790),

    /** Switch dump `000X.bin`: 843 600 bytes, plaintext (SPEC §2.2). */
    SWITCH(843600, 0x617A0),
}

/** One of the four 0x240-record arrays inside a single story block (SPEC §5, §14). */
internal enum class CyberSleuthSlotKind(
    val prefix: String,
    val storyOffset: Int,
    val count: Int,
    val stride: Int,
    val container: SaveContainer,
) {
    PARTY("party", 0x31A8C, 11, 0x240, SaveContainer.PARTY),
    BANK("bank", 0x00640, 300, 0x240, SaveContainer.BANK),
    FARM("farm", 0x2A944, 50, 0x244, SaveContainer.FARM),
    GUEST("guest", 0x3334C, 2, 0x240, SaveContainer.UNASSIGNED),
}

internal data class CyberSleuthRecordLocation(
    val block: Int,
    val kind: CyberSleuthSlotKind,
    val slot: Int,
    val offset: Int,
    val stride: Int,
)

internal data class DecodedCyberSleuthSave(val plain: ByteArray, val platform: CyberSleuthPlatform)

/** Decoded + placed on-disk container. PC files are re-encrypted, Switch files stay plaintext (SPEC §15). */
internal object CyberSleuthContainer {
    fun decodeDetected(bytes: ByteArray): DecodedCyberSleuthSave {
        val platform = CyberSleuthPlatform.values().firstOrNull { it.fileBytes == bytes.size }
            ?: throw SaveReadException(SaveReadFailure.UNSUPPORTED_FORMAT)
        val plain = try {
            if (platform == CyberSleuthPlatform.PC) CyberSleuthCrypto.decryptSaveFile(bytes) else bytes.copyOf()
        } catch (_: IllegalArgumentException) {
            throw SaveReadException(SaveReadFailure.INVALID_CONTAINER)
        }
        if (!versionLooksPlausible(plain)) {
            plain.fill(0)
            throw SaveReadException(
                if (platform == CyberSleuthPlatform.PC) SaveReadFailure.INVALID_CONTAINER
                else SaveReadFailure.UNRECOGNIZED_LAYOUT
            )
        }
        return DecodedCyberSleuthSave(plain, platform)
    }

    fun encode(plain: ByteArray, platform: CyberSleuthPlatform): ByteArray {
        require(plain.size == platform.fileBytes) { "Cyber Sleuth plain image is exactly ${platform.fileBytes} bytes" }
        return if (platform == CyberSleuthPlatform.PC) CyberSleuthCrypto.encryptSaveFile(plain) else plain.copyOf()
    }

    /** SPEC §15.1 step 2: the first u32 of a real save (the version, 0x13) is small. */
    private fun versionLooksPlausible(plain: ByteArray): Boolean {
        if (plain.size < 4) return false
        val version = CyberSleuthLayout.u32(plain, 0)
        return version in 0L..0x100L
    }
}

/**
 * Offsets of the Cyber Sleuth Complete Edition save format (SPEC §4–§6). Absolute CS-block offsets
 * are identical on PC and Switch; only the story-block stride and the PC obfuscation differ.
 *
 * Record field offsets are given both as the raw SPEC "record offset" (main 0x240 slot) and as
 * Digimon-relative `D_*` offsets. Every Digimon field sits at `record + digimonOffset(kind) + D_*`
 * — i.e. record +0x0C + n in party/bank/guest and record +0x10 + n in farm slots (SPEC §6).
 */
internal object CyberSleuthLayout {
    /** CS story block base; HM base = 0xB010 + storyStride (SPEC §4). */
    const val CS_STORY_BASE = 0xB010
    const val STORY_BLOCK_COUNT = 2

    /**
     * StorySave `bankSize`: the number of unlocked bank slots (capacity), NOT the
     * filled-record count. A retail PC save had 125 here with only 23 `isFilled`
     * bank entries.
     */
    const val BANK_SIZE_OFFSET = 0x2A940
    const val BANK_SIZE_MAX_SANE = 300

    const val RECORD_BYTES = 0x240
    const val FARM_RECORD_BYTES = 0x244
    const val NAME_BYTES = 72

    const val DIGIMON_OFFSET_MAIN = 0x0C
    const val DIGIMON_OFFSET_FARM = 0x10

    // Digimon-relative offsets (SPEC §6 table "record off" minus 0x0C).
    const val D_UNIQUE_ID = 0x000
    const val D_SPECIES = 0x004
    const val D_ELEMENT = 0x008
    const val D_TYPE = 0x00C
    const val D_STAGE = 0x010
    const val D_NAME = 0x014
    const val D_MEMORY_COST = 0x05C
    const val D_LEVEL = 0x068
    const val D_LEVEL_CAP_BONUS = 0x06A
    const val D_LEVEL_CAP_BASE = 0x06C
    const val D_EXP = 0x070
    const val D_GROWTH_TYPE = 0x074
    const val D_PERSONALITY = 0x078
    const val D_CURRENT_HP = 0x07C
    const val D_BASE_HP = 0x080
    const val D_TRAINED_HP = 0x084
    const val D_CURRENT_SP = 0x088
    const val D_BASE_SP = 0x08C
    const val D_TRAINED_SP = 0x090
    const val D_BASE_ATK = 0x092
    const val D_TRAINED_ATK = 0x094
    const val D_BASE_DEF = 0x096
    const val D_TRAINED_DEF = 0x098
    const val D_BASE_INT = 0x09A
    const val D_TRAINED_INT = 0x09C
    const val D_BASE_SPD = 0x09E
    const val D_TRAINED_SPD = 0x0A0
    const val D_ABI = 0x0A2
    const val D_CAM = 0x0A4
    const val D_MOVES = 0x0A8
    const val D_LEARNED_MOVES = 0x0D8
    const val D_OVERFLOW_MOVES = 0x178
    const val D_SUPPORT_SKILL = 0x218
    const val D_NUM_EQUIP_SLOTS = 0x21C
    const val D_EQUIP = 0x21E
    const val D_ACCESSORY = 0x224
    const val D_LEADER_OF_FARM = 0x226
    const val D_TOTAL_TRAINED_HP = 0x228
    const val DIGIMON_BYTES = 0x234

    /** One `{u32 kind; u32 skillId}` pair; learned and overflow pools hold 20 each (SPEC §6.1). */
    const val MOVE_SLOT_BYTES = 8
    const val MOVE_SLOT_COUNT = 20
    const val EQUIPPED_MOVE_COUNT = 6

    const val EMPTY_SKILL_KIND = -1 // 0xFFFFFFFF, the game's empty-move marker (SPEC §6.1)

    fun storyBase(block: Int, platform: CyberSleuthPlatform): Int {
        require(block in 0 until STORY_BLOCK_COUNT) { "Cyber Sleuth has two story blocks" }
        return CS_STORY_BASE + block * platform.storyStride
    }

    fun digimonOffset(kind: CyberSleuthSlotKind): Int =
        if (kind == CyberSleuthSlotKind.FARM) DIGIMON_OFFSET_FARM else DIGIMON_OFFSET_MAIN

    fun blockPrefix(block: Int): String = if (block == 0) "cs" else "hm"

    fun recordKey(block: Int, kind: CyberSleuthSlotKind, slot: Int): String =
        "${blockPrefix(block)}:${kind.prefix}:$slot"

    fun recordOffset(storyBase: Int, kind: CyberSleuthSlotKind, slot: Int): Int {
        require(slot in 0 until kind.count) { "Slot $slot is outside ${kind.prefix}" }
        return storyBase + kind.storyOffset + slot * kind.stride
    }

    fun locate(recordKey: String, platform: CyberSleuthPlatform): CyberSleuthRecordLocation {
        val parts = recordKey.split(':')
        require(parts.size == 3) { "Invalid Cyber Sleuth record key: $recordKey" }
        val block = when (parts[0]) {
            "cs" -> 0
            "hm" -> 1
            else -> throw IllegalArgumentException("Invalid Cyber Sleuth story block: ${parts[0]}")
        }
        val kind = CyberSleuthSlotKind.values().firstOrNull { it.prefix == parts[1] }
            ?: throw IllegalArgumentException("Invalid Cyber Sleuth container: ${parts[1]}")
        val slot = parts[2].toIntOrNull() ?: throw IllegalArgumentException("Invalid Cyber Sleuth slot: ${parts[2]}")
        require(slot in 0 until kind.count) { "Slot $slot is outside ${kind.prefix}" }
        val storyBase = storyBase(block, platform)
        return CyberSleuthRecordLocation(block, kind, slot, recordOffset(storyBase, kind, slot), kind.stride)
    }

    fun isFilled(plain: ByteArray, recordOffset: Int): Boolean =
        recordOffset in plain.indices && (plain[recordOffset].toInt() and 0xFF) != 0

    fun u32(bytes: ByteArray, offset: Int): Long =
        (0 until 4).fold(0L) { value, index ->
            value or ((bytes[offset + index].toLong() and 0xFF) shl (index * 8))
        }

    fun u16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    fun putU32(bytes: ByteArray, offset: Int, value: Long) {
        repeat(4) { index -> bytes[offset + index] = (value ushr (index * 8)).toByte() }
    }

    fun putU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = value.toByte()
        bytes[offset + 1] = (value ushr 8).toByte()
    }

    fun saturatingInt(value: Long): Int =
        when {
            value > Int.MAX_VALUE -> Int.MAX_VALUE
            value < Int.MIN_VALUE -> Int.MIN_VALUE
            else -> value.toInt()
        }

    /** Displayed HP = stored baseHP x 10 (SPEC §6); other stats are 1:1. */
    fun displayMaxHp(storedBaseHp: Long): Int = saturatingInt(storedBaseHp * 10L)

    /** Stored baseHP for a displayed HP total; the reference editor divides by 10 when writing. */
    fun storedBaseHp(displayHp: Int): Int = (displayHp / 10).coerceAtLeast(0)
}

/**
 * Read-only native reader for Digimon Story: Cyber Sleuth Complete Edition save files (PC Steam and
 * Switch), both games' story blocks inside one file.
 *
 * Detection is by the exact container length: 843 568 B (PC, decrypt with `@Lilimon`) or
 * 843 600 B (Switch, plaintext). Structure is then the SPEC §4/§5 layout: CS block at 0xB010, HM
 * block at 0xB010 + 0x617A0 (Switch) / 0x61790 (PC); `party[11]`, `bank[300]` (with `bankSize`),
 * `farm[5][10]` and `guest[2]` are all 0x240/0x244 Digimon records.
 *
 * Only filled records are reported. Species ids outside the shipped 366-entry table are kept as-is
 * (modded/future ids are a diagnostic, never a rejection); names are the raw stored record names,
 * not species names. No checksum exists, so nothing is validated beyond the container/layout.
 * See game-save-core/SAVE_READING_STANDARD.md.
 */
class CyberSleuthSaveReader : GameSaveReader {
    override val gameId: String = GAME_ID
    override val maxInputBytes: Int = FILE_BYTES_SWITCH

    override fun acceptsLength(length: Int): Boolean =
        length == FILE_BYTES_PC || length == FILE_BYTES_SWITCH

    override fun read(bytes: ByteArray): SaveObservation {
        if (!acceptsLength(bytes.size)) throw SaveReadException(SaveReadFailure.UNSUPPORTED_FORMAT)
        val decoded = CyberSleuthContainer.decodeDetected(bytes)
        val plain = decoded.plain
        try {
            val records = mutableListOf<ObservedDigimon>()
            for (block in 0 until CyberSleuthLayout.STORY_BLOCK_COUNT) {
                records += readStoryBlock(plain, decoded.platform, block)
            }
            // A repeated uniqueId is identity evidence within the file, not a reason to hide a record.
            val duplicated = records.mapNotNull { it.nativeIdentity }
                .groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            val finalRecords = records.map { record ->
                if (record.nativeIdentity in duplicated)
                    record.copy(issues = record.issues + RecordIssue.DUPLICATE_IDENTITY)
                else record
            }
            return SaveObservation(
                gameId = GAME_ID,
                formatProfile = PROFILE,
                codecVersion = CODEC_VERSION,
                contentRevision = revision(bytes),
                records = finalRecords,
                notices = listOf(
                    ObservationNotice.SPECIES_MAPPING_PENDING,
                    ObservationNotice.IDENTITY_RESEARCH_PENDING,
                    ObservationNotice.SAVE_INTEGRITY_UNVERIFIED,
                ),
                capabilities = SaveCapabilities(canImportSnapshot = true, provisionalSnapshotCopy = true),
            )
        } finally {
            plain.fill(0)
        }
    }

    private fun readStoryBlock(plain: ByteArray, platform: CyberSleuthPlatform, block: Int): List<ObservedDigimon> {
        val storyBase = CyberSleuthLayout.storyBase(block, platform)
        val records = mutableListOf<ObservedDigimon>()
        // Party, bank, farm, guest order matches the SPEC layout order.
        for (kind in listOf(CyberSleuthSlotKind.PARTY, CyberSleuthSlotKind.BANK,
            CyberSleuthSlotKind.FARM, CyberSleuthSlotKind.GUEST)) {
            for (slot in 0 until kind.count) {
                val offset = CyberSleuthLayout.recordOffset(storyBase, kind, slot)
                if (!CyberSleuthLayout.isFilled(plain, offset)) continue
                records += parseRecord(plain, offset, platform, block, kind, slot)
            }
        }
        return records
    }

    private fun parseRecord(plain: ByteArray, offset: Int, platform: CyberSleuthPlatform, block: Int,
        kind: CyberSleuthSlotKind, slot: Int): ObservedDigimon {
        val digimon = offset + CyberSleuthLayout.digimonOffset(kind)
        fun fieldU32(relative: Int): Long = CyberSleuthLayout.u32(plain, digimon + relative)
        fun fieldU16(relative: Int): Int = CyberSleuthLayout.u16(plain, digimon + relative)

        val uniqueId = fieldU32(CyberSleuthLayout.D_UNIQUE_ID)
        val species = fieldU32(CyberSleuthLayout.D_SPECIES)
        val name = readName(plain, digimon + CyberSleuthLayout.D_NAME)
        val level = fieldU16(CyberSleuthLayout.D_LEVEL)
        val exp = fieldU32(CyberSleuthLayout.D_EXP)
        val personality = fieldU32(CyberSleuthLayout.D_PERSONALITY)
        val currentHp = fieldU32(CyberSleuthLayout.D_CURRENT_HP)
        val baseHp = fieldU32(CyberSleuthLayout.D_BASE_HP)
        val trainedHp = fieldU16(CyberSleuthLayout.D_TRAINED_HP)
        val currentSp = fieldU32(CyberSleuthLayout.D_CURRENT_SP)
        val baseSp = fieldU32(CyberSleuthLayout.D_BASE_SP)
        val trainedSp = fieldU16(CyberSleuthLayout.D_TRAINED_SP)
        val attack = fieldU16(CyberSleuthLayout.D_BASE_ATK)
        val trainedAtk = fieldU16(CyberSleuthLayout.D_TRAINED_ATK)
        val defense = fieldU16(CyberSleuthLayout.D_BASE_DEF)
        val trainedDef = fieldU16(CyberSleuthLayout.D_TRAINED_DEF)
        val spirit = fieldU16(CyberSleuthLayout.D_BASE_INT)
        val trainedInt = fieldU16(CyberSleuthLayout.D_TRAINED_INT)
        val speed = fieldU16(CyberSleuthLayout.D_BASE_SPD)
        val trainedSpd = fieldU16(CyberSleuthLayout.D_TRAINED_SPD)
        val abi = fieldU16(CyberSleuthLayout.D_ABI)
        val cam = fieldU16(CyberSleuthLayout.D_CAM)

        // Trained bonuses are displayed on top of the base fields (validated on a retail save):
        // max HP = (baseHP + trainedHP / 100) * 10, other displayed stats = base + trained / 100.
        val maxHp = CyberSleuthLayout.saturatingInt((baseHp + trainedHp / 100) * 10L)
        val maxSp = CyberSleuthLayout.saturatingInt(baseSp + trainedSp / 100)
        val displayedAttack = attack + trainedAtk / 100
        val displayedDefense = defense + trainedDef / 100
        val displayedSpirit = spirit + trainedInt / 100
        val displayedSpeed = speed + trainedSpd / 100

        val issues = buildList {
            if (uniqueId == 0L) add(RecordIssue.MISSING_IDENTITY)
            if (!CyberSleuthGameData.isKnownSpeciesId(species)) add(RecordIssue.IMPLAUSIBLE_VALUES)
            if (kind == CyberSleuthSlotKind.GUEST) add(RecordIssue.GUEST_RECORD)
            if (kind == CyberSleuthSlotKind.FARM) add(RecordIssue.FARM_OWNERSHIP_UNVERIFIED)
            if (name.contains('\uFFFD')) add(RecordIssue.UNKNOWN_NAME_CODES)
        }
        val recordBase64 = Base64.getEncoder()
            .encodeToString(plain.copyOfRange(offset, offset + kind.stride))
        return ObservedDigimon(
            recordKey = CyberSleuthLayout.recordKey(block, kind, slot),
            container = kind.container,
            position = slot + 1,
            nativeSpeciesId = species,
            storedName = name,
            level = level,
            personalityId = if (personality == 0L) null else CyberSleuthLayout.saturatingInt(personality),
            identityCandidate = uniqueId,
            issues = issues,
            totalExp = exp,
            talentRaw = null,
            bondRaw = cam.toFloat(),
            previousSpeciesIds = emptyList(),
            nativeRecordBase64 = recordBase64,
            nativeIdentity = if (uniqueId == 0L) null
                else "${CyberSleuthLayout.blockPrefix(block)}-uid:$uniqueId",
            nativeParameters = NativeStatParameters(
                hp = CyberSleuthLayout.saturatingInt(currentHp).coerceIn(0, maxHp),
                maxHp = maxHp,
                mp = CyberSleuthLayout.saturatingInt(currentSp).coerceIn(0, maxSp),
                maxMp = maxSp,
                attack = displayedAttack,
                defense = displayedDefense,
                spirit = displayedSpirit,
                speed = displayedSpeed,
                aptitude = abi,
                expCounters = listOf(exp),
                saveBlock = 1,
                saveSequence = null,
            ),
        )
    }

    /** The stored nickname: zero-padded ASCII in a 72-byte field (SPEC §11). */
    private fun readName(plain: ByteArray, offset: Int): String {
        var end = offset
        val limit = offset + CyberSleuthLayout.NAME_BYTES
        while (end < limit && plain[end].toInt() != 0) end++
        return String(plain, offset, end - offset, Charsets.US_ASCII)
    }

    companion object {
        /** The whole Complete Edition file (CS + HM story blocks) is one game/save identity. */
        const val GAME_ID = "digimon_story_cyber_sleuth_ce"

        /** Decrypted layout is shared by PC and Switch; the editor re-encodes the source container. */
        const val PROFILE = "cyber-sleuth-ce-v1"
        const val CODEC_VERSION = 1

        const val FILE_BYTES_PC = 843568
        const val FILE_BYTES_SWITCH = 843600

        const val PARTY_COUNT = 11
        const val BANK_COUNT = 300
        const val FARM_COUNT = 50
        const val GUEST_COUNT = 2
    }
}
