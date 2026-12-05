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
        val gameData = com.tamerslab.gamesave.TimeStrangerGameData.load()
        val knownSpecies = gameData.species(state.speciesId) != null
        // A known retail species can still be created at level 1 from its native table; a modded
        // species has no table to derive those values from and needs the seeded story block.
        if (story == null && !knownSpecies) return null
        val exp = if (knownSpecies) gameData.expForLevel(state.speciesId, level) else 0L
        val record = try {
            if (knownSpecies) {
                TimeStrangerRecordFactory.create(state.speciesId, state.displayName, level,
                    state.personalityId.coerceIn(1, 16), totals = totals,
                    expTotal = exp, random = random)
            } else {
                // A mod added this species; the retail table cannot supply base stats or a curve.
                TimeStrangerRecordFactory.createModded(state.speciesId, state.displayName, level,
                    state.personalityId.coerceIn(1, 16), totals = totals, random = random)
            }
        } catch (_: IllegalArgumentException) {
            return null
        }
        val stats = totals ?: if (knownSpecies) TimeStrangerSpeciesTable.load().createdStats(state.speciesId, level) else null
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

    /** Unknown modded species: an app-scaled estimate, used only to seed the shared story block. */
    fun fallback(level: Int, app: com.tamerslab.gamesave.WorldDsStatConversion.AppStats): CreationStats {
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
        return CreationStats(boundedLevel, hp, hp, mp, mp, attack, defense, spirit, speed, null)
    }
}

