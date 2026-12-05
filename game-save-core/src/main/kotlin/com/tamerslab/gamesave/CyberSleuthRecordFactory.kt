package com.tamerslab.gamesave

/**
 * Builds one brand-new 0x240-byte Cyber Sleuth Digimon record (SPEC §6). The editor assigns the
 * per-save `uniqueId` when the record is inserted; a record from here has `isFilled = 1` and
 * `uniqueId = 0`.
 *
 * **Creation semantics are experimental and unverified in-game** (SPEC §6.2/§15.2, STATUS §3–§5):
 * the shipped reference editor cannot create Digimon at all, so `isFilled`/`uniqueId`/`bankSize`
 * write behaviour has never been observed in retail. Callers must present created records as
 * experimental, and a real in-game save experiment is required before marking this production.
 *
 * Values written follow SPEC §6 exactly:
 *  * displayed HP = stored `baseHP` x 10, and `currentHP` is stored 1:1; current SP and all other
 *    base stats are 1:1;
 *  * name is ASCII, zero-padded into the full 72-byte field (not the reference editor's 17/19-byte
 *    mistake);
 *  * every move slot is the game's empty marker `kind = 0xFFFFFFFF`, `id = 0`;
 *  * trained bonuses, support skill, equipment and accessory are zero.
 */
object CyberSleuthRecordFactory {
    const val RECORD_BYTES = CyberSleuthLayout.RECORD_BYTES

    /**
     * A brand-new main-roster record.
     *
     * [totals] are displayed stat totals. Two shapes are accepted because the project's shared
     * story stats use the 7-value order `hp, sp, atk, def, int, spi, spd`, while Cyber Sleuth has
     * no separate SPI and stores one INT that the app exposes through `spirit`:
     *  * 7 values — `hp, sp, atk, def, int, spi, spd` (index 5 SPI folds into Cyber Sleuth's INT);
     *  * 6 values — `hp, sp, atk, def, int, spd`.
     * Null keeps zeroed stats (the caller supplies the real values).
     */
    fun create(
        speciesId: Long,
        name: String,
        level: Int,
        personalityId: Int,
        element: Int = 0,
        type: Int = 0,
        stage: Int = 0,
        memoryCost: Int = 0,
        totals: IntArray? = null,
        abi: Int = 0,
        cam: Int = 0,
        exp: Long = 0,
        growthType: Int = 0,
        levelCapBonus: Int = 0,
        levelCapBase: Int = 0,
    ): ByteArray {
        require(speciesId in 0L..0xFFFF_FFFFL) { "Species id must fit the stored u32" }
        require(level in 0..0xFFFF) { "Level must fit the stored u16" }
        require(personalityId >= 0) { "Personality id must fit the stored u32" }
        require(element >= 0 && type >= 0 && stage >= 0) { "Element/type/stage must fit the stored u32" }
        require(memoryCost in 0..0xFFFF) { "Memory cost must fit the stored u16" }
        require(abi in 0..0xFFFF) { "ABI must fit the stored u16" }
        require(cam in 0..0xFFFF) { "CAM must fit the stored u16" }
        require(exp in 0L..0xFFFF_FFFFL) { "EXP must fit the stored u32" }

        val stats = statTotals(totals)
        val record = ByteArray(RECORD_BYTES)
        record[0] = 1 // isFilled
        val digimon = CyberSleuthLayout.DIGIMON_OFFSET_MAIN
        fun put32(relative: Int, value: Long) = CyberSleuthLayout.putU32(record, digimon + relative, value)
        fun put16(relative: Int, value: Int) = CyberSleuthLayout.putU16(record, digimon + relative, value)

        put32(CyberSleuthLayout.D_UNIQUE_ID, 0) // assigned by CyberSleuthSaveEditor on insert
        put32(CyberSleuthLayout.D_SPECIES, speciesId)
        put32(CyberSleuthLayout.D_ELEMENT, element.toLong())
        put32(CyberSleuthLayout.D_TYPE, type.toLong())
        put32(CyberSleuthLayout.D_STAGE, stage.toLong())
        writeName(record, digimon + CyberSleuthLayout.D_NAME, name)
        put16(CyberSleuthLayout.D_MEMORY_COST, memoryCost)
        put16(CyberSleuthLayout.D_LEVEL, level)
        put16(CyberSleuthLayout.D_LEVEL_CAP_BONUS, levelCapBonus)
        put16(CyberSleuthLayout.D_LEVEL_CAP_BASE, levelCapBase)
        put32(CyberSleuthLayout.D_EXP, exp)
        put32(CyberSleuthLayout.D_GROWTH_TYPE, growthType.toLong())
        put32(CyberSleuthLayout.D_PERSONALITY, personalityId.toLong())
        // Displayed HP = stored baseHP * 10 (SPEC §6); currentHP is 1:1.
        put32(CyberSleuthLayout.D_CURRENT_HP, stats[0].toLong())
        put32(CyberSleuthLayout.D_BASE_HP, CyberSleuthLayout.storedBaseHp(stats[0]).toLong())
        put32(CyberSleuthLayout.D_CURRENT_SP, stats[1].toLong())
        put32(CyberSleuthLayout.D_BASE_SP, stats[1].toLong())
        put16(CyberSleuthLayout.D_BASE_ATK, stats[2])
        put16(CyberSleuthLayout.D_BASE_DEF, stats[3])
        put16(CyberSleuthLayout.D_BASE_INT, stats[4])
        put16(CyberSleuthLayout.D_BASE_SPD, stats[5])
        put16(CyberSleuthLayout.D_ABI, abi)
        put16(CyberSleuthLayout.D_CAM, cam)
        clearMoveSlots(record, digimon, CyberSleuthLayout.D_MOVES)
        clearMoveSlots(record, digimon, CyberSleuthLayout.D_LEARNED_MOVES)
        clearMoveSlots(record, digimon, CyberSleuthLayout.D_OVERFLOW_MOVES)
        put32(CyberSleuthLayout.D_SUPPORT_SKILL, 0)
        return record
    }

    /**
     * Builds a record using the game's own shipped parameters: element/type/stage/memory, growth
     * type, level cap and EXP threshold all come from `CyberSleuthGameData`, and null [totals] are
     * the game's own created-at-level values. The level is capped to the species' retail max level.
     * Species outside the shipped table (mods/unknown) fall back to caller values, never throw.
     */
    fun createFromGameData(
        speciesId: Long,
        name: String,
        level: Int,
        personalityId: Int,
        totals: IntArray? = null,
        abi: Int = 0,
        cam: Int = 0,
        exp: Long? = null,
    ): ByteArray {
        val info = CyberSleuthGameData.species(speciesId)
        // The bundled mod table supplies the same metadata for ids the retail tables do not know;
        // without a level cap/curve the game rewrites a transferred record as level 0.
        val mod = CyberSleuthGameData.modSpecies(speciesId)
        val capped = CyberSleuthGameData.cappedLevel(speciesId, level)
        val resolvedTotals = totals ?: CyberSleuthGameData.createdTotals(speciesId, capped)
        val resolvedExp = exp ?: CyberSleuthGameData.expForLevel(speciesId, capped) ?: 0L
        val record = create(
            speciesId = speciesId,
            name = name,
            level = capped,
            personalityId = personalityId,
            element = info?.element ?: mod?.element ?: 0,
            type = info?.type ?: mod?.type ?: 0,
            stage = info?.stage ?: mod?.stage ?: 0,
            memoryCost = info?.memoryCost ?: mod?.memoryCost ?: 0,
            totals = resolvedTotals,
            abi = abi,
            cam = cam,
            exp = resolvedExp.coerceIn(0L, 0xFFFF_FFFFL),
            growthType = info?.growthType ?: mod?.growthType ?: 0,
            levelCapBonus = info?.maxLevel ?: mod?.maxLevel ?: 0,
            levelCapBase = 0,
        )
        applyDefaultMoves(record, speciesId, capped, CyberSleuthLayout.DIGIMON_OFFSET_MAIN)
        return record
    }

    /**
     * Repairs a record whose move/support block is completely empty, which is what an older app
     * version wrote and what crashes the retail move screen. A record that already carries any move
     * or support skill is returned unchanged; the player's own learned/equipped set is never
     * overwritten. Works for both 0x240 main and 0x244 farm records.
     */
    fun ensureDefaultMoves(record: ByteArray): ByteArray {
        val digimon = when (record.size) {
            CyberSleuthLayout.RECORD_BYTES -> CyberSleuthLayout.DIGIMON_OFFSET_MAIN
            CyberSleuthLayout.FARM_RECORD_BYTES -> CyberSleuthLayout.DIGIMON_OFFSET_FARM
            else -> return record.copyOf()
        }
        if (digimon + CyberSleuthLayout.D_SUPPORT_SKILL + 4 > record.size) return record.copyOf()
        val hasSupport = CyberSleuthLayout.u32(record, digimon + CyberSleuthLayout.D_SUPPORT_SKILL) != 0L
        var hasMove = false
        for (relative in listOf(CyberSleuthLayout.D_MOVES, CyberSleuthLayout.D_LEARNED_MOVES,
            CyberSleuthLayout.D_OVERFLOW_MOVES)) {
            repeat(CyberSleuthLayout.MOVE_SLOT_COUNT) { index ->
                val at = digimon + relative + index * CyberSleuthLayout.MOVE_SLOT_BYTES + 4
                if (CyberSleuthLayout.u32(record, at) != 0L) hasMove = true
            }
        }
        if (hasSupport || hasMove) return record.copyOf()
        val species = CyberSleuthLayout.u32(record, digimon + CyberSleuthLayout.D_SPECIES)
        val level = CyberSleuthLayout.u16(record, digimon + CyberSleuthLayout.D_LEVEL)
        val repaired = record.copyOf()
        applyDefaultMoves(repaired, species, level, digimon)
        return repaired
    }

    /**
     * A fresh game-created Digimon has its special move(s) first (kind 0), then every table move
     * unlocked by its level (kind 1), copied to the learned pool; the first six are equipped. Writing
     * an empty move/support block makes the game crash when the Digimon's move screen opens.
     */
    private fun applyDefaultMoves(record: ByteArray, speciesId: Long, level: Int, digimonOffset: Int) {
        val moveSet = CyberSleuthMovesetData.forSpecies(speciesId) ?: return
        val entries = mutableListOf<Pair<Long, Long>>()
        moveSet.specialMoves.forEach { skill -> entries += 0L to skill }
        moveSet.learnedMoves.filter { it.level <= level }.forEach { move -> entries += 1L to move.id }
        val unique = entries.filter { it.second != 0L }.distinctBy { it.second }
        writeMoveSlots(record, digimonOffset, CyberSleuthLayout.D_MOVES,
            unique.take(CyberSleuthLayout.EQUIPPED_MOVE_COUNT))
        writeMoveSlots(record, digimonOffset, CyberSleuthLayout.D_LEARNED_MOVES,
            unique.take(CyberSleuthLayout.MOVE_SLOT_COUNT))
        CyberSleuthLayout.putU32(record, digimonOffset + CyberSleuthLayout.D_SUPPORT_SKILL,
            moveSet.supportSkill.toLong())
        record[digimonOffset + CyberSleuthLayout.D_NUM_EQUIP_SLOTS] = moveSet.equipSlots.toByte()
    }

    private fun writeMoveSlots(record: ByteArray, digimonOffset: Int, relative: Int,
        moves: List<Pair<Long, Long>>) {
        val start = digimonOffset + relative
        repeat(CyberSleuthLayout.MOVE_SLOT_COUNT) { index ->
            val at = start + index * CyberSleuthLayout.MOVE_SLOT_BYTES
            val move = moves.getOrNull(index)
            CyberSleuthLayout.putU32(record, at, move?.first ?: 0xFFFF_FFFFL)
            CyberSleuthLayout.putU32(record, at + 4, move?.second ?: 0L)
        }
    }

    /**
     * Rewrites the per-save unique id of an existing main/farm record. Used when an individual
     * evolved since its last story visit: the new species is generated but keeps the old native slot.
     */
    fun withUniqueId(record: ByteArray, uniqueId: Long): ByteArray {
        require(uniqueId in 0L..0xFFFF_FFFFL) { "Cyber Sleuth uniqueId must fit the stored u32" }
        val digimon = when (record.size) {
            CyberSleuthLayout.RECORD_BYTES -> CyberSleuthLayout.DIGIMON_OFFSET_MAIN
            CyberSleuthLayout.FARM_RECORD_BYTES -> CyberSleuthLayout.DIGIMON_OFFSET_FARM
            else -> throw IllegalArgumentException("A Cyber Sleuth record is 0x240 or 0x244 bytes")
        }
        val copy = record.copyOf()
        CyberSleuthLayout.putU32(copy, digimon + CyberSleuthLayout.D_UNIQUE_ID, uniqueId)
        return copy
    }

    /** Normalizes a supplied stat block to `hp, sp, atk, def, int, spd`; null means all zeroes. */
    internal fun statTotals(totals: IntArray?): IntArray {
        if (totals == null) return IntArray(6)
        require(totals.size == 6 || totals.size == 7) {
            "Cyber Sleuth stats are 6 (hp, sp, atk, def, int, spd) or 7 (hp, sp, atk, def, int, spi, spd) values, got ${totals.size}"
        }
        val speedIndex = if (totals.size == 7) 6 else 5
        return intArrayOf(totals[0], totals[1], totals[2], totals[3], totals[4], totals[speedIndex])
    }

    private fun writeName(record: ByteArray, offset: Int, name: String) {
        val encoded = name.toByteArray(Charsets.US_ASCII)
        encoded.copyInto(record, offset, 0, minOf(encoded.size, CyberSleuthLayout.NAME_BYTES))
    }

    /** Every empty move slot is the game's own marker: kind 0xFFFFFFFF, id 0 (SPEC §6.1). */
    private fun clearMoveSlots(record: ByteArray, digimon: Int, relative: Int) {
        val emptyKind = 0xFFFF_FFFFL
        repeat(CyberSleuthLayout.MOVE_SLOT_COUNT) { index ->
            val at = digimon + relative + index * 8
            CyberSleuthLayout.putU32(record, at, emptyKind)
            CyberSleuthLayout.putU32(record, at + 4, 0)
        }
    }
}
