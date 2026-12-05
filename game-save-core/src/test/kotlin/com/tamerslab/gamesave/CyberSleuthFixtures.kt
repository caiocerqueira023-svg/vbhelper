package com.tamerslab.gamesave

import java.security.MessageDigest

/**
 * Synthetic Cyber Sleuth containers built directly from the SPEC §4/§5/§6 offsets, so the tests
 * cover the documented absolute layout instead of the reader's own constants where it matters.
 * All images start as plaintext; [pcImage] applies the real SPEC §3 obfuscation.
 */
internal object CyberSleuthFixtures {
    /** SPEC §0: Switch `StorySave` stride, HM block at 0xB010 + this. */
    const val SWITCH_STRIDE = 0x617A0

    /** SPEC §0: PC `StorySave` stride (16 bytes shorter). */
    const val PC_STRIDE = 0x61790

    /** SPEC §4: CS block base, identical on both platforms. */
    const val CS_BLOCK_BASE = 0xB010

    // SPEC §5 StorySave-relative offsets.
    const val BANK_STORY_OFFSET = 0x640
    const val BANK_SIZE_STORY_OFFSET = 0x2A940
    const val FARM_STORY_OFFSET = 0x2A944
    const val PARTY_STORY_OFFSET = 0x31A8C
    const val GUEST_STORY_OFFSET = 0x3334C

    data class PlacedRecord(
        val block: Int,
        val kind: CyberSleuthSlotKind,
        val slot: Int,
        val bytes: ByteArray,
    )

    fun placed(block: Int, kind: CyberSleuthSlotKind, slot: Int, bytes: ByteArray): PlacedRecord =
        PlacedRecord(block, kind, slot, bytes)

    /**
     * A plaintext image for one platform with records at the SPEC offsets. `bankSizes` is the
     * unlocked bank capacity per story block (NOT the filled count — a retail save had 125 capacity
     * with 23 filled records); both blocks default to the full 300 slots so insertion tests can work.
     */
    fun image(platform: CyberSleuthPlatform, records: List<PlacedRecord> = emptyList(),
        bankSizes: Map<Int, Int> = emptyMap()): ByteArray {
        val image = ByteArray(platform.fileBytes)
        CyberSleuthLayout.putU32(image, 0, 0x13) // the version word of a real save
        for (placed in records) {
            val storyBase = CS_BLOCK_BASE + placed.block * platform.storyStride
            val offset = when (placed.kind) {
                CyberSleuthSlotKind.PARTY -> storyBase + PARTY_STORY_OFFSET + placed.slot * 0x240
                CyberSleuthSlotKind.BANK -> storyBase + BANK_STORY_OFFSET + placed.slot * 0x240
                CyberSleuthSlotKind.FARM -> storyBase + FARM_STORY_OFFSET + placed.slot * 0x244
                CyberSleuthSlotKind.GUEST -> storyBase + GUEST_STORY_OFFSET + placed.slot * 0x240
            }
            require(offset + placed.bytes.size <= platform.fileBytes) { "fixture record outside the image" }
            placed.bytes.copyInto(image, offset)
        }
        val capacities = bankSizes.toMutableMap()
        for (block in 0..1) capacities.putIfAbsent(block, CyberSleuthSlotKind.BANK.count)
        for ((block, size) in capacities) {
            CyberSleuthLayout.putU32(image, CS_BLOCK_BASE + block * platform.storyStride +
                BANK_SIZE_STORY_OFFSET, size.toLong())
        }
        return image
    }

    fun switchImage(records: List<PlacedRecord> = emptyList(), bankSizes: Map<Int, Int> = emptyMap()): ByteArray =
        image(CyberSleuthPlatform.SWITCH, records, bankSizes)

    /** [image] with the real PC `@Lilimon` obfuscation applied. */
    fun pcImage(records: List<PlacedRecord> = emptyList(), bankSizes: Map<Int, Int> = emptyMap()): ByteArray =
        CyberSleuthCrypto.encryptSaveFile(image(CyberSleuthPlatform.PC, records, bankSizes))

    /** A factory-built 0x240 record with an explicit per-save id (the editor would assign one). */
    fun record(speciesId: Long = 50, name: String = "Agumon", level: Int = 10, personalityId: Int = 3,
        uniqueId: Long = 1, totals: IntArray? = intArrayOf(1200, 300, 400, 350, 300, 280),
        abi: Int = 10, cam: Int = 20, exp: Long = 100): ByteArray {
        val record = CyberSleuthRecordFactory.create(speciesId, name, level, personalityId,
            element = 1, type = 2, stage = 3, memoryCost = 6, totals = totals, abi = abi, cam = cam, exp = exp)
        CyberSleuthLayout.putU32(record,
            CyberSleuthLayout.DIGIMON_OFFSET_MAIN + CyberSleuthLayout.D_UNIQUE_ID, uniqueId)
        return record
    }

    /** The same record in the farm's 0x244 shape (three opaque words before the Digimon block). */
    fun farmRecord(main: ByteArray): ByteArray {
        require(main.size == 0x240) { "A main Cyber Sleuth record is 0x240 bytes" }
        val farm = ByteArray(0x244)
        main.copyInto(farm, 0, 0, 0x0C)
        main.copyInto(farm, 0x10, 0x0C, 0x240)
        return farm
    }

    /** Decrypted image of a container, so tests can assert raw offsets (bank size etc.). */
    fun plainOf(containerBytes: ByteArray): ByteArray = when (containerBytes.size) {
        CyberSleuthPlatform.PC.fileBytes -> CyberSleuthCrypto.decryptSaveFile(containerBytes)
        else -> containerBytes.copyOf()
    }

    fun bankSize(containerBytes: ByteArray, block: Int = 0): Long {
        val plain = plainOf(containerBytes)
        try {
            val stride = if (containerBytes.size == CyberSleuthPlatform.PC.fileBytes) PC_STRIDE else SWITCH_STRIDE
            return CyberSleuthLayout.u32(plain, CS_BLOCK_BASE + block * stride + BANK_SIZE_STORY_OFFSET)
        } finally {
            plain.fill(0)
        }
    }

    fun revisionOf(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
