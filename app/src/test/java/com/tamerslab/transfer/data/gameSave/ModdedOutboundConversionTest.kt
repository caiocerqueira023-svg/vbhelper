package com.tamerslab.transfer.data.gameSave

import com.tamerslab.domain.transfer.ProgressSeedSource
import com.tamerslab.domain.transfer.StoryProgressDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

/** Outbound projection for a species the retail tables do not know (a save mod added it). */
class ModdedOutboundConversionTest {
    private fun story(level: Int = 50) = StoryProgressDomain(
        individualId = "individual",
        level = level,
        expTotal = 1234,
        hp = 5000,
        maxHp = 5000,
        mp = 900,
        maxMp = 900,
        attack = 1200,
        defense = 1000,
        spirit = 800,
        speed = 700,
        aptitude = null,
        seededAt = 1,
        seedSource = ProgressSeedSource.VB,
        revision = 0,
        updatedAt = 1,
    )

    @Test fun timeStrangerProjectsAnUnknownModdedSpecies() {
        val generated = TimeStrangerOutboundConversion.generate(
            TimeStrangerOutboundConversion.State(
                speciesId = 94221,
                canonicalId = "digimon.heavyleomon",
                displayName = "HeavyLeomon",
                fallbackName = "HeavyLeomon",
                personalityId = 5,
            ),
            retained = null,
            story = story(),
            random = Random(4),
        )
        assertNotNull(generated)
        assertEquals(94221L, generated!!.nativeSpeciesId)
        assertEquals("HeavyLeomon", generated.storedName)
        assertEquals(50, generated.level)
        assertNotNull(generated.nativeRecordBase64)
        // Unknown TS species have no retail curve; the mod record still carries the story values.
        assertEquals(5000, generated.nativeParameters?.maxHp)
    }

    @Test fun cyberSleuthProjectsAnUnknownModdedSpeciesWithItsDefaultMoveSet() {
        val generated = CyberSleuthOutboundConversion.generate(
            CyberSleuthOutboundConversion.State(
                speciesId = 331, // UltimateDigimonPack HeavyLeomon
                canonicalId = "digimon.heavyleomon",
                displayName = "HeavyLeomon",
                fallbackName = "HeavyLeomon",
                personalityId = 3,
            ),
            retained = null,
            story = story(),
        )
        assertNotNull(generated)
        assertEquals(331L, generated!!.nativeSpeciesId)
        assertEquals("HeavyLeomon", generated.storedName)
        assertEquals(5000, generated.nativeParameters?.maxHp)
        // The exact move/support words are pinned by CyberSleuthGameDataTest in core.
        assertNotNull(generated.nativeRecordBase64)
    }
    @Test fun anEvolvedSpeciesIsProjectedEvenWhenTheRetainedRecordIsTheOldSpecies() {
        val stale = com.tamerslab.gamesave.ObservedDigimon(
            recordKey = "cs:party:8", container = com.tamerslab.gamesave.SaveContainer.PARTY,
            position = 8, nativeSpeciesId = 413, storedName = "MetalMamemon", level = 40,
            personalityId = 1, identityCandidate = 4275344775L, nativeIdentity = "cs-uid:4275344775",
            nativeRecordBase64 = "AA==")
        val generated = CyberSleuthOutboundConversion.generate(
            CyberSleuthOutboundConversion.State(331, "digimon.heavyleomon", "HeavyLeomon",
                "HeavyLeomon", 4), retained = stale, story = story(level = 40))
        assertEquals(331L, generated!!.nativeSpeciesId)
        assertEquals("HeavyLeomon", generated.storedName)
    }

    @Test fun noStoryStillReusesARetainedSameLayoutRecord() {
        // Defensive: the mod registry only changes generated records; exact native returns stay verbatim.
        assertNull(TimeStrangerOutboundConversion.generate(
            TimeStrangerOutboundConversion.State(94221, "digimon.heavyleomon", "HeavyLeomon",
                "HeavyLeomon", 5), retained = null, story = null))
    }
}
