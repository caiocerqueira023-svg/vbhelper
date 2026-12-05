package com.tamerslab.world

import com.tamerslab.hardware.nfc.data.NfcCharacter
import com.tamerslab.domain.card.CardCharacter
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class WorldSpawnSelectorTest {
    @Test
    fun `a species has one chance even when present on multiple cards`() {
        val agumonVariants = (1L..3L).map { cardId -> character(id = cardId, cardId = cardId, name = byteArrayOf(1)) }
        val gabumon = character(id = 4, cardId = 4, name = byteArrayOf(2))
        val characters = agumonVariants + gabumon
        val counts = mutableMapOf<Long, Int>()

        repeat(40_000) {
            val selected = WorldSpawnSelector.selectCharacter(characters, random = Random(it))!!
            val species = if (selected.nameSprite.contentEquals(byteArrayOf(1))) 1L else 2L
            counts[species] = (counts[species] ?: 0) + 1
        }

        val agumonRate = counts.getValue(1L) / 40_000.0
        assertTrue("Agumon rate was $agumonRate", abs(agumonRate - 0.5) < 0.02)
    }

    @Test
    fun `available stage weights are normalized instead of falling back to another stage`() {
        val characters = listOf(
            character(id = 1, cardId = 1, stage = 2, name = byteArrayOf(2)),
            character(id = 2, cardId = 2, stage = 3, name = byteArrayOf(3))
        )
        var childCount = 0

        repeat(50_000) {
            if (WorldSpawnSelector.selectCharacter(characters, random = Random(it))!!.stage == 2) childCount++
        }

        // 0.40 / (0.40 + 0.30): only stages that have loaded Digimon participate.
        assertTrue(abs(childCount / 50_000.0 - (0.40 / 0.70)) < 0.02)
    }

    @Test
    fun `canonical species names group variants whose name sprites differ`() {
        val characters = listOf(
            character(id = 1, cardId = 1, name = byteArrayOf(1)),
            character(id = 2, cardId = 2, name = byteArrayOf(9)),
            character(id = 3, cardId = 3, name = byteArrayOf(2))
        )
        var agumonCount = 0

        repeat(30_000) {
            val selected = WorldSpawnSelector.selectCharacter(
                characters,
                speciesNames = mapOf(1L to "Agumon", 2L to "agumon", 3L to "Gabumon"),
                random = Random(it)
            )!!
            if (selected.id != 3L) agumonCount++
        }

        assertTrue(abs(agumonCount / 30_000.0 - 0.5) < 0.02)
    }

    @Test
    fun `favored attribute receives thirty percent biome share while normal rolls stay uniform`() {
        val virus = character(
            id = 1,
            cardId = 1,
            name = byteArrayOf(1),
            attribute = NfcCharacter.Attribute.Virus
        )
        val vaccine = character(
            id = 2,
            cardId = 2,
            name = byteArrayOf(2),
            attribute = NfcCharacter.Attribute.Vaccine
        )
        var virusCount = 0

        repeat(50_000) {
            if (
                WorldSpawnSelector.selectCharacter(
                    characters = listOf(virus, vaccine),
                    favoredAttribute = NfcCharacter.Attribute.Virus,
                    random = Random(it)
                )!!.attribute == NfcCharacter.Attribute.Virus
            ) {
                virusCount++
            }
        }

        // 30% of rolls choose Virus, and the remaining 70% are 50/50.
        assertTrue(abs(virusCount / 50_000.0 - 0.65) < 0.02)
    }

    @Test
    fun `null biome attribute keeps species selection completely neutral`() {
        val virus = character(
            id = 1,
            cardId = 1,
            name = byteArrayOf(1),
            attribute = NfcCharacter.Attribute.Virus
        )
        val vaccine = character(
            id = 2,
            cardId = 2,
            name = byteArrayOf(2),
            attribute = NfcCharacter.Attribute.Vaccine
        )
        var virusCount = 0

        repeat(40_000) {
            if (
                WorldSpawnSelector.selectCharacter(
                    characters = listOf(virus, vaccine),
                    favoredAttribute = null,
                    random = Random(it)
                )!!.attribute == NfcCharacter.Attribute.Virus
            ) {
                virusCount++
            }
        }

        assertTrue(abs(virusCount / 40_000.0 - 0.5) < 0.02)
    }

    @Test
    fun `placeholder-art characters are never selected as wild encounters`() {
        val placeholderOnly = character(
            id = 1,
            cardId = 1,
            name = byteArrayOf(1),
            spriteId = com.tamerslab.species.PlaceholderSprite.ID.toLong()
        )
        val real = character(id = 2, cardId = 2, name = byteArrayOf(2))

        repeat(2_000) { seed ->
            val selected = WorldSpawnSelector.selectCharacter(
                characters = listOf(placeholderOnly, real),
                random = Random(seed)
            )
            // The neutral placeholder is the app's data marker, never a wild Digimon.
            assertTrue(selected != null && selected.id == 2L)
        }
    }

    @Test
    fun `a pool made only of placeholder art selects nothing`() {
        val placeholderOnly = character(
            id = 1,
            cardId = 1,
            name = byteArrayOf(1),
            spriteId = com.tamerslab.species.PlaceholderSprite.ID.toLong()
        )
        assertTrue(WorldSpawnSelector.selectCharacter(listOf(placeholderOnly)) == null)
    }

    @Test
    fun `placeholder rows spawn only when the app bakes their VB artwork`() {
        val bakedCatalogSpecies = character(
            id = 1,
            cardId = 0,
            name = byteArrayOf(1),
            spriteId = com.tamerslab.species.PlaceholderSprite.ID.toLong()
        )
        val appMarker = character(
            id = 2,
            cardId = 0,
            name = byteArrayOf(2),
            spriteId = com.tamerslab.species.PlaceholderSprite.ID.toLong()
        )
        val imported = character(id = 3, cardId = 3, name = byteArrayOf(3))
        val names = mapOf(1L to "Agumon", 2L to "Marker", 3L to "Gabumon")

        repeat(2_000) { seed ->
            val selected = WorldSpawnSelector.selectCharacter(
                characters = listOf(bakedCatalogSpecies, appMarker, imported),
                speciesNames = names,
                placeholderAllowedIds = setOf(bakedCatalogSpecies.id),
                random = Random(seed)
            )
            // The baked species draws its bundled VB frames; any other placeholder stays out.
            assertTrue(selected != null && selected.id in setOf(1L, 3L))
        }
    }

    private fun character(
        id: Long,
        cardId: Long,
        stage: Int = 2,
        name: ByteArray,
        attribute: NfcCharacter.Attribute = NfcCharacter.Attribute.Vaccine,
        spriteId: Long = id,
    ) = CardCharacter(
        id = id,
        cardId = cardId,
        spriteId = spriteId,
        charaIndex = 0,
        stage = stage,
        attribute = attribute,
        baseHp = 0,
        baseBp = 0,
        baseAp = 0,
        nameSprite = name,
        nameWidth = 1,
        nameHeight = 1
    )
}
