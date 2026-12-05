package com.tamerslab.transfer.data.gameSave

import com.tamerslab.domain.transfer.ProgressSeedSource
import com.tamerslab.domain.transfer.StoryProgressDomain
import com.tamerslab.gamesave.NativeStatParameters
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.SaveContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class CyberSleuthProgressTest {
    private fun story(maxHp: Int = 1000, attack: Int = 320): StoryProgressDomain = StoryProgressDomain(
        individualId = "individual",
        level = 30,
        expTotal = 123_456,
        hp = maxHp,
        maxHp = maxHp,
        mp = 670,
        maxMp = 672,
        attack = attack,
        defense = 310,
        spirit = 550,
        speed = 380,
        aptitude = null,
        seededAt = 1,
        seedSource = ProgressSeedSource.STORY,
        revision = 0,
        updatedAt = 1,
    )

    private fun record(): ObservedDigimon = ObservedDigimon(
        recordKey = "cs:party:0",
        container = SaveContainer.PARTY,
        position = 1,
        nativeSpeciesId = 50,
        storedName = "Agumon",
        level = 30,
        personalityId = 2,
        identityCandidate = 7,
        totalExp = 123_456,
        nativeIdentity = "cs-uid:7",
        nativeParameters = NativeStatParameters(900, 1000, 670, 672, 320, 310, 550, 380, 80,
            listOf(123_456), 1),
    )

    @Test fun retainedRecordDecodesIntoTheSharedStoryBlock() {
        val snapshot = StoryProgressTracking.fromRecord(record(), "digimon_story_cyber_sleuth_ce")
        assertNotNull(snapshot)
        assertEquals(30, snapshot!!.level)
        assertEquals(1000, snapshot.maxHp)
        assertEquals(550, snapshot.spirit)
        assertEquals(80, snapshot.aptitude)
    }

    @Test fun firstVisitSeedUsesTheGamesOwnCreatedAtLevelValues() {
        val app = com.tamerslab.gamesave.WorldDsStatConversion.AppStats(
            stage = 3, baseHp = 80, baseBp = 60, baseAp = 90,
            trainingHp = 200, trainingBp = 150, trainingAp = 250, vitalPoints = 5000)
        // Angewomon, level 17: values validated against a real retail save record.
        val authenticated = CyberSleuthCreationStats.statsFor(148, 17, app)
        assertTrue(authenticated.authentic)
        assertEquals(17, authenticated.level)
        assertEquals(620, authenticated.hp)
        assertEquals(120, authenticated.mp)
        assertEquals(42, authenticated.attack)
        assertEquals(64, authenticated.defense)
        assertEquals(145, authenticated.spirit)
        assertEquals(104, authenticated.speed)
        // The species' retail cap applies when the record is written (Wanyamon max level 9)...
        val capped = CyberSleuthCreationStats.statsFor(321, 50, app)
        assertTrue(capped.authentic)
        assertEquals(9, capped.level)
        // ...but the shared story block can keep the partner's own level for other story titles.
        val shared = CyberSleuthCreationStats.statsFor(321, 50, app, respectLevelCap = false)
        assertTrue(shared.authentic)
        assertEquals(50, shared.level)
        assertTrue(shared.hp > capped.hp)
        // A modded/unknown species id still produces usable, clearly non-authentic values.
        val unknown = CyberSleuthCreationStats.statsFor(424242, 40, app)
        assertFalse(unknown.authentic)
        assertTrue(unknown.hp > 0 && unknown.attack > 0)
    }

    @Test fun outboundWritesStoryStatsWithGameStructuralFields() {
        val state = CyberSleuthOutboundConversion.State(
            speciesId = 148, canonicalId = "digimon.angewomon", displayName = "Angewomon",
            fallbackName = "Angewomon", personalityId = 4,
        )
        assertNull(CyberSleuthOutboundConversion.generate(state, retained = null, story = null))
        val generated = CyberSleuthOutboundConversion.generate(state, retained = null, story = story())
        assertNotNull(generated)
        val bytes = Base64.getDecoder().decode(generated!!.nativeRecordBase64)
        assertEquals(0x240, bytes.size)
        assertEquals(1, bytes[0].toInt())
        val digimon = 0x0C
        assertEquals(148L, u32(bytes, digimon + 0x004))
        assertEquals(30, u16(bytes, digimon + 0x068))
        assertEquals(40, u16(bytes, digimon + 0x06A)) // retail max level is the level cap
        assertEquals(6L, u32(bytes, digimon + 0x074)) // real growth type
        assertEquals(1000L, u32(bytes, digimon + 0x07C))
        assertEquals(100L, u32(bytes, digimon + 0x080))
        assertEquals(320, u16(bytes, digimon + 0x092))
        assertEquals(550, u16(bytes, digimon + 0x09A))
        // EXP is the game's own curve threshold for the level, not the shared story counter.
        assertEquals(29_783L, u32(bytes, digimon + 0x070))
        assertEquals(30, generated.level)
        assertNull(generated.nativeIdentity)
    }

    @Test fun outboundCapsTheLevelToTheSpeciesRetailMaximum() {
        val state = CyberSleuthOutboundConversion.State(
            speciesId = 321, canonicalId = "digimon.wanyamon", displayName = "Wanyamon",
            fallbackName = "Wanyamon", personalityId = 1,
        )
        val generated = CyberSleuthOutboundConversion.generate(state, retained = null, story = story())!!
        assertEquals(9, generated.level)
    }

    @Test fun appStatConversionStaysInTrainingBands() {
        val native = CyberSleuthStatConversion.nativeStats(record())!!
        val app = CyberSleuthStatConversion.toApp(
            native, com.tamerslab.gamesave.WorldDsStatConversion.AppStats(stage = 3, baseHp = 100, baseBp = 50, baseAp = 50))
        assertEquals(CyberSleuthStatConversion.vitalPointsForLevel(30), app.vitalPoints)
        assertTrue(app.trainingHp in 0..999)
        assertTrue(app.trainingBp in 0..999)
        assertTrue(app.trainingAp in 0..999)
    }

    @Test fun saveLocationHintsAndWriterCapabilitiesExistForBothNewTitles() {
        for (game in listOf(com.tamerslab.navigation.TransferGame.TIME_STRANGER,
            com.tamerslab.navigation.TransferGame.CYBER_SLEUTH)) {
            assertNotNull(com.tamerslab.transfer.ui.saveLocationHint(game))
            assertTrue(TransferGameCapabilities.readsStorySave(game))
            assertTrue(TransferGameCapabilities.hasNativeWriter(game))
            assertTrue(TransferGameCapabilities.hasWiredWriter(game))
            assertTrue(TransferGameCapabilities.hasWiredMover(game))
            assertTrue(TransferGameCapabilities.sendDestinations(game).contains(com.tamerslab.gamesave.SaveContainer.PARTY))
        }
    }

    private fun u32(bytes: ByteArray, offset: Int): Long =
        (0 until 4).fold(0L) { value, index -> value or ((bytes[offset + index].toLong() and 255) shl (index * 8)) }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 255) or ((bytes[offset + 1].toInt() and 255) shl 8)
}
