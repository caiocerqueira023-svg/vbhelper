package com.tamerslab.transfer.data.gameSave

import com.tamerslab.domain.transfer.StoryProgressDomain
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.TimeStrangerRecordFactory
import com.tamerslab.gamesave.SaveContainer
import java.util.Base64

/**
 * Outbound projection for Digimon Story: Time Stranger. A retained record from this layout is
 * reused verbatim; a record from another title is synthesized from the shared story block using
 * the game's own species base stats and growth curves.
 */
internal object TimeStrangerOutboundConversion {
    data class State(
        val speciesId: Long,
        val canonicalId: String,
        val displayName: String,
        val fallbackName: String,
        val personalityId: Int,
    )

    fun generate(state: State, retained: ObservedDigimon?, story: StoryProgressDomain?,
        random: kotlin.random.Random = kotlin.random.Random.Default): ObservedDigimon? {
        if (story == null && retained != null) return retained
        val level = (story?.level ?: 1).coerceIn(1, 99)
        val totals = story?.let(::totalsOf)
        // The record level and EXP must satisfy the game curve: a level-3 record with EXP 0 is
        // structurally present but the game refuses to render the Digimon in its UI.
        val exp = com.tamerslab.gamesave.TimeStrangerGameData.load().expForLevel(state.speciesId, level)
        val record = try {
            TimeStrangerRecordFactory.create(state.speciesId, state.displayName, level,
                state.personalityId.coerceIn(1, 16), totals = totals,
                expTotal = exp, random = random)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val stats = totals ?: TimeStrangerSpeciesTable.load().createdStats(state.speciesId, level)
        return ObservedDigimon(
            recordKey = "generated",
            container = SaveContainer.PARTY,
            position = 0,
            nativeSpeciesId = state.speciesId,
            storedName = state.displayName,
            level = level,
            personalityId = state.personalityId.coerceIn(1, 16),
            identityCandidate = 0,
            totalExp = exp,
            talentRaw = level.coerceAtLeast(50).toLong() * 1000,
            bondRaw = 100f,
            nativeRecordBase64 = Base64.getEncoder().encodeToString(record),
            nativeIdentity = null,
            nativeParameters = com.tamerslab.gamesave.NativeStatParameters(
                hp = stats?.getOrNull(0) ?: 1,
                maxHp = stats?.getOrNull(0) ?: 1,
                mp = stats?.getOrNull(1) ?: 0,
                maxMp = stats?.getOrNull(1) ?: 0,
                attack = stats?.getOrNull(2) ?: 0,
                defense = stats?.getOrNull(3) ?: 0,
                spirit = stats?.getOrNull(5) ?: 0,
                speed = stats?.getOrNull(6) ?: 0,
                aptitude = (level.coerceAtLeast(50)),
                expCounters = listOf(exp),
                saveBlock = 1,
            ),
        )
    }

    /** Shared story values in the game's stat order: hp, sp, atk, def, int, spi, spd. */
    fun totalsOf(story: StoryProgressDomain): IntArray = intArrayOf(
        story.maxHp.coerceAtLeast(1),
        story.maxMp.coerceAtLeast(0),
        story.attack.coerceAtLeast(0),
        story.defense.coerceAtLeast(0),
        // Time Stranger has no separate intelligence in the shared block; split the difference.
        ((story.attack.coerceAtLeast(0) + story.spirit.coerceAtLeast(0)) / 2),
        story.spirit.coerceAtLeast(0),
        story.speed.coerceAtLeast(0),
    )

    fun defaultPersonalityId(individualNumber: Int): Int = individualNumber.coerceIn(1, 16)
}

/** The stats Time Stranger itself gives a species created at a level (base + growth). */
internal class TimeStrangerCreationStats(
    private val table: TimeStrangerSpeciesTable = TimeStrangerSpeciesTable.load(),
) : NativeCreationStats {
    override fun statsFor(speciesId: Long, level: Int): CreationStats? {
        val stats = table.createdStats(speciesId, level) ?: return null
        return CreationStats(
            level = level.coerceIn(1, 99),
            hp = stats[0],
            maxHp = stats[0],
            mp = stats[1],
            maxMp = stats[1],
            attack = stats[2],
            defense = stats[3],
            spirit = stats[5],
            speed = stats[6],
            aptitude = null,
        )
    }
}

