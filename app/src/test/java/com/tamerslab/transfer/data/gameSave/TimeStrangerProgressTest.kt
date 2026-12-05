package com.tamerslab.transfer.data.gameSave

import com.tamerslab.domain.transfer.StoryProgressDomain
import com.tamerslab.domain.transfer.ProgressSeedSource
import com.tamerslab.gamesave.NativeStatParameters
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.SaveContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeStrangerProgressTest {
    private fun record(level: Int = 20, hp: Int = 900, maxHp: Int = 1000): ObservedDigimon =
        ObservedDigimon(
            recordKey = "main:4096",
            container = SaveContainer.PARTY,
            position = 1,
            nativeSpeciesId = 2,
            storedName = "Lunamon",
            level = level,
            personalityId = 5,
            identityCandidate = 0x12345678,
            totalExp = 41322,
            talentRaw = 50_000,
            bondRaw = 100f,
            nativeIdentity = "ts-hash:305419896",
            nativeParameters = NativeStatParameters(hp, maxHp, 670, 672, 320, 310, 550, 380, 50,
                listOf(41322), 1),
        )

    private fun story(): StoryProgressDomain = StoryProgressDomain(
        individualId = "individual",
        level = 20,
        expTotal = 41322,
        hp = 900,
        maxHp = 1000,
        mp = 670,
        maxMp = 672,
        attack = 320,
        defense = 310,
        spirit = 550,
        speed = 380,
        aptitude = null,
        seededAt = 1,
        seedSource = ProgressSeedSource.VB,
        revision = 0,
        updatedAt = 1,
    )

    @Test fun retainedRecordDecodesIntoTheSharedStoryBlock() {
        val snapshot = StoryProgressTracking.fromRecord(record(), "digimon_story_time_stranger_pc")
        assertNotNull(snapshot)
        assertEquals(20, snapshot!!.level)
        assertEquals(41322L, snapshot.expTotal)
        assertEquals(1000, snapshot.maxHp)
        assertEquals(550, snapshot.spirit)
        assertEquals(380, snapshot.speed)
    }

    @Test fun storyBlockProjectsIntoTheGamesStatOrder() {
        val totals = StoryProgressTracking.toTsNative(story())
        assertEquals(1000, totals[0])
        assertEquals(672, totals[1])
        assertEquals(320, totals[2])
        assertEquals(310, totals[3])
        assertEquals((320 + 550) / 2, totals[4])
        assertEquals(550, totals[5])
        assertEquals(380, totals[6])
    }

    @Test fun outboundGenerationUsesTheShippedSpeciesData() {
        val state = TimeStrangerOutboundConversion.State(2, "digimon.lunamon", "Lunamon", "Lunamon", 5)
        val generated = TimeStrangerOutboundConversion.generate(state, retained = null, story = story(),
            random = kotlin.random.Random(5))
        assertNotNull(generated)
        assertNotNull(generated!!.nativeRecordBase64)
        assertEquals(20, generated.level)
        assertEquals(2L, generated.nativeSpeciesId)
        assertNull(generated.nativeIdentity)
        assertEquals(1000, generated.nativeParameters?.maxHp)
        // The record's EXP belongs to the species' own level curve, not the shared story counter.
        assertEquals(com.tamerslab.gamesave.TimeStrangerGameData.load().expForLevel(2, 20),
            generated.totalExp)
    }

    @Test fun outboundGenerationWithoutStoryFallsBackToNativeCreationStats() {
        val state = TimeStrangerOutboundConversion.State(2, "digimon.lunamon", "Lunamon", "Lunamon", 5)
        val generated = TimeStrangerOutboundConversion.generate(state, retained = null, story = null,
            random = kotlin.random.Random(6))
        assertNotNull(generated)
        // Level 1 creation: base HP 489, growth at level 1 is zero.
        assertEquals(489, generated!!.nativeParameters?.maxHp)
    }

    @Test fun statConversionRoundTripsIntoAppTrainingBands() {
        val native = TimeStrangerStatConversion.nativeStats(record())!!
        val app = TimeStrangerStatConversion.toApp(native,
            com.tamerslab.gamesave.WorldDsStatConversion.AppStats(stage = 3, baseHp = 100, baseBp = 50, baseAp = 50))
        assertEquals(TimeStrangerStatConversion.vitalPointsForLevel(20), app.vitalPoints)
        assertTrue(app.trainingHp in 0..999)
        assertTrue(app.trainingBp in 0..999)
        assertTrue(app.trainingAp in 0..999)
    }

    @Test fun saveLocationHintsExistForBothNewTitles() {
        val hints = listOf(
            com.tamerslab.navigation.TransferGame.TIME_STRANGER,
            com.tamerslab.navigation.TransferGame.CYBER_SLEUTH,
        )
        for (game in hints) {
            assertTrue(com.tamerslab.transfer.ui.saveLocationHint(game) != null)
            assertTrue(com.tamerslab.transfer.data.gameSave.TransferGameCapabilities.readsStorySave(game))
        }
    }
}
