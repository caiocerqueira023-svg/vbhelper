package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.CyberSleuthGameData
import com.tamerslab.gamesave.WorldDsStatConversion

/**
 * Cyber Sleuth first-transfer stat policy.
 *
 * The retail game stores final stats and, unlike the NDS titles, exposes no "create an arbitrary
 * Digimon" call, but the shipped parameter tables (base stats, growth type, EXP curve) and the
 * created-at-level rule are now extracted from the PC data and validated against a real save:
 *
 *     stored = base / 100 + growth * (level - 1) / 100
 *     displayed HP = stored * 10, other displayed stats = stored
 *
 * First-visit creation therefore uses the game's own values. Only an unknown/modded species id
 * (outside the shipped 375-species table) falls back to a documented app-progress projection so the
 * transfer never blocks. The shared story block is written once, after a successful transfer.
 */
internal object CyberSleuthCreationStats {
    data class Created(
        val level: Int,
        val hp: Int,
        val mp: Int,
        val attack: Int,
        val defense: Int,
        val spirit: Int,
        val speed: Int,
        val authentic: Boolean,
    )

    /**
     * [respectLevelCap] caps the created value to the species' retail max level (used when writing an
     * actual record). The shared story block keeps the partner's own level so another story title is
     * not forced down by a destination's stage cap; only the Cyber Sleuth record itself is capped.
     */
    fun statsFor(speciesId: Long, level: Int, app: WorldDsStatConversion.AppStats,
        respectLevelCap: Boolean = true): Created {
        val effective = if (respectLevelCap) CyberSleuthGameData.cappedLevel(speciesId, level)
        else level.coerceIn(1, 99)
        val native = CyberSleuthGameData.createdTotals(speciesId, effective)
        if (native != null) {
            return Created(effective, native[0], native[1], native[2], native[3], native[4], native[5],
                authentic = true)
        }
        return fallback(effective, app)
    }

    /** Unknown modded species: keep the old level/app-scaled estimate, clearly marked non-authentic. */
    private fun fallback(level: Int, app: WorldDsStatConversion.AppStats): Created {
        val boundedLevel = level.coerceIn(1, 99)
        val stage = app.stage.coerceIn(0, 5)
        val hp = (120 + boundedLevel * 40 + stage * 70 + app.baseHp * 2 + app.trainingHp * 2)
            .coerceIn(1, 99_999)
        val mp = (60 + boundedLevel * 12 + stage * 20 + app.baseBp + app.trainingBp)
            .coerceIn(0, 99_999)
        val attack = (40 + boundedLevel * 6 + stage * 10 + app.baseAp + app.trainingAp * 3)
            .coerceIn(1, 65_535)
        val defense = (35 + boundedLevel * 6 + stage * 10 + app.baseBp + app.trainingBp * 3)
            .coerceIn(1, 65_535)
        val spirit = (35 + boundedLevel * 5 + stage * 8 + app.baseAp + app.trainingAp * 2)
            .coerceIn(1, 65_535)
        val speed = (30 + boundedLevel * 4 + stage * 8 + app.trainingBp * 2)
            .coerceIn(1, 65_535)
        return Created(boundedLevel, hp, mp, attack, defense, spirit, speed, authentic = false)
    }
}
