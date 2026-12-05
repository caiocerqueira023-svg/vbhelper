package com.tamerslab.transfer.data.gameSave

import com.tamerslab.domain.transfer.StoryProgressDomain
import com.tamerslab.gamesave.CyberSleuthGameData
import com.tamerslab.gamesave.CyberSleuthRecordFactory
import com.tamerslab.gamesave.NativeStatParameters
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.SaveContainer
import java.util.Base64

/**
 * Outbound projection for Cyber Sleuth Complete Edition. A retained record from this layout is
 * reused verbatim. A record from another title writes the shared story values as the final displayed
 * stats (the game stores maxima and does not recompute them) while every structural field — element,
 * type, stage, memory, growth type, level cap, EXP threshold — comes from the retail game tables.
 * The level is capped to the species' in-game max level so the written record stays valid.
 */
internal object CyberSleuthOutboundConversion {
    data class State(
        val speciesId: Long,
        val canonicalId: String,
        val displayName: String,
        val fallbackName: String,
        val personalityId: Int,
    )

    fun generate(state: State, retained: ObservedDigimon?, story: StoryProgressDomain?): ObservedDigimon? {
        if (story == null && retained != null) return retained
        if (story == null) return null
        val level = CyberSleuthGameData.cappedLevel(state.speciesId, story.level)
        val totals = totalsOf(story)
        val exp = CyberSleuthGameData.expForLevel(state.speciesId, level) ?: story.expTotal
        val record = try {
            CyberSleuthRecordFactory.createFromGameData(
                speciesId = state.speciesId,
                name = state.displayName,
                level = level,
                personalityId = state.personalityId.coerceIn(1, 8),
                totals = totals,
                exp = exp.coerceIn(0L, 0xFFFF_FFFFL),
            )
        } catch (_: IllegalArgumentException) {
            return null
        }
        return ObservedDigimon(
            recordKey = "generated",
            container = SaveContainer.PARTY,
            position = 0,
            nativeSpeciesId = state.speciesId,
            storedName = state.displayName,
            level = level,
            personalityId = state.personalityId.coerceIn(1, 8),
            identityCandidate = 0,
            totalExp = exp,
            bondRaw = 0f,
            nativeRecordBase64 = Base64.getEncoder().encodeToString(record),
            nativeIdentity = null,
            nativeParameters = NativeStatParameters(
                hp = totals[0], maxHp = totals[0], mp = totals[1], maxMp = totals[1],
                attack = totals[2], defense = totals[3], spirit = totals[4], speed = totals[5],
                aptitude = 0, expCounters = listOf(exp), saveBlock = 1),
        )
    }

    /** Cyber Sleuth's own six displayed stats: hp, sp, atk, def, int, spd. */
    fun totalsOf(story: StoryProgressDomain): IntArray = intArrayOf(
        story.maxHp.coerceIn(1, 999_999),
        story.maxMp.coerceIn(0, 99_999),
        // ATK/DEF/INT/SPD are u16 in the record.
        story.attack.coerceIn(0, 65_535),
        story.defense.coerceIn(0, 65_535),
        story.spirit.coerceIn(0, 65_535),
        story.speed.coerceIn(0, 65_535),
    )

    fun defaultPersonalityId(individualNumber: Int): Int = individualNumber.coerceIn(1, 8)
}
