package com.tamerslab.world

import com.tamerslab.hardware.nfc.data.NfcCharacter
import com.tamerslab.domain.card.CardCharacter
import com.tamerslab.species.PlaceholderSprite
import java.util.Locale
import kotlin.random.Random

/**
 * Selects a wild Digimon in two independent steps:
 *
 * 1. Select an available stage according to [STAGE_WEIGHTS].
 * 2. Select one species uniformly within that stage, then one of its imported
 *    card variants uniformly. A biome can use 30% of these rolls to favor an
 *    attribute, while the remaining 70% remains fully uniform.
 *
 * An official/manual species name, when available, is the canonical identity.
 * Otherwise the name sprite stored on the card is used as a deterministic
 * fallback. The stage is deliberately part of the key: a species in different
 * stages is a different spawn candidate.
 */
internal object WorldSpawnSelector {
    private val STAGE_WEIGHTS = listOf(
        0 to 0.00,
        1 to 0.15,
        2 to 0.40,
        3 to 0.30,
        4 to 0.10,
        5 to 0.05
    )

    fun selectCharacter(
        characters: List<CardCharacter>,
        speciesNames: Map<Long, String?> = emptyMap(),
        favoredAttribute: NfcCharacter.Attribute? = null,
        random: Random = Random.Default,
        /**
         * Characters allowed to spawn even though their stored sprite is the placeholder: catalog
         * species whose VB artwork ships inside the app, so the radar can draw their bundled frames.
         */
        placeholderAllowedIds: Set<Long> = emptySet(),
    ): CardCharacter? {
        // A character that only has the neutral placeholder artwork can never be a wild encounter:
        // it would appear as the app's own "no artwork" marker on the radar, not as a Digimon.
        val spawnable = characters.filter {
            it.spriteId != PlaceholderSprite.ID.toLong() || it.id in placeholderAllowedIds
        }
        if (spawnable.isEmpty()) return null
        val speciesByStage = spawnable
            .groupBy { it.stage }
            .mapValues { (_, variants) ->
                variants.groupBy { it.speciesKey(speciesNames[it.id]) }.values.toList()
            }

        val availableStages = STAGE_WEIGHTS.filter { (stage, _) -> speciesByStage[stage]?.isNotEmpty() == true }
        if (availableStages.isEmpty()) return null

        val stage = pickWeightedStage(availableStages, random)
        val species = speciesByStage.getValue(stage)
        val favoredSpecies = favoredAttribute?.let { attribute ->
            species.filter { variants -> variants.any { it.attribute == attribute } }
        }.orEmpty()
        val useFavoredSpecies = favoredSpecies.isNotEmpty() &&
            random.nextDouble() < FAVORED_ATTRIBUTE_CHANCE
        val variants = (if (useFavoredSpecies) favoredSpecies else species).random(random)

        // A favored roll must actually produce the favored attribute. In the
        // normal 70% path every imported variant remains equally likely.
        return if (useFavoredSpecies) {
            variants.filter { it.attribute == favoredAttribute }.random(random)
        } else {
            variants.random(random)
        }
    }

    private fun pickWeightedStage(stages: List<Pair<Int, Double>>, random: Random): Int {
        val roll = random.nextDouble() * stages.sumOf { it.second }
        var cumulative = 0.0
        for ((stage, weight) in stages) {
            cumulative += weight
            if (roll < cumulative) return stage
        }
        return stages.last().first
    }

    private const val FAVORED_ATTRIBUTE_CHANCE = 0.30

    private fun CardCharacter.speciesKey(speciesName: String?) = SpeciesKey(
        stage = stage,
        speciesName = speciesName?.trim()?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT),
        nameSprite = nameSprite,
        nameWidth = nameWidth,
        nameHeight = nameHeight
    )

    private class SpeciesKey(
        private val stage: Int,
        private val speciesName: String?,
        private val nameSprite: ByteArray,
        private val nameWidth: Int,
        private val nameHeight: Int
    ) {
        override fun equals(other: Any?): Boolean = other is SpeciesKey &&
            stage == other.stage &&
            speciesName == other.speciesName &&
            (speciesName != null || (
                nameWidth == other.nameWidth &&
                    nameHeight == other.nameHeight &&
                    nameSprite.contentEquals(other.nameSprite)
                ))

        override fun hashCode(): Int = if (speciesName != null) {
            31 * stage + speciesName.hashCode()
        } else {
            (((stage * 31) + nameWidth) * 31 + nameHeight) * 31 + nameSprite.contentHashCode()
        }
    }
}
