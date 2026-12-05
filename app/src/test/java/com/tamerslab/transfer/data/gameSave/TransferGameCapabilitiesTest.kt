package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.NdsStoryProfiles
import com.tamerslab.gamesave.SaveObservation
import com.tamerslab.navigation.TransferGame
import org.junit.Assert.*
import org.junit.Test

class TransferGameCapabilitiesTest {
    private fun observation(gameId: String, profile: String, codec: Int = 1) =
        SaveObservation(gameId, profile, codec, "revision", emptyList(), emptyList())

    @Test fun worldDsIsTheRegisteredNdsStoryOriginAndWiredWriter() {
        assertTrue(TransferGameCapabilities.readsNdsStory(TransferGame.WORLD_DS))
        assertTrue(TransferGameCapabilities.hasNativeWriter(TransferGame.WORLD_DS))
        assertTrue(TransferGameCapabilities.hasWiredWriter(TransferGame.WORLD_DS))
        assertEquals(NdsStoryProfiles.WORLD_DS, TransferGameCapabilities.writerProfile(TransferGame.WORLD_DS)?.profile)
    }

    @Test fun dawnAndDuskAreReadableAndHaveAVerifiedCoreEditor() {
        for (game in listOf(TransferGame.DAWN, TransferGame.DUSK)) {
            assertTrue(TransferGameCapabilities.readsNdsStory(game))
            assertTrue(TransferGameCapabilities.hasNativeWriter(game))
            assertEquals(NdsStoryProfiles.DAWN_DUSK, TransferGameCapabilities.writerProfile(game)?.profile)
            assertTrue(TransferGameCapabilities.hasWiredWriter(game))
        }
    }

    @Test fun lostEvolutionIsReadableAndHasAWiredWriter() {
        assertTrue(TransferGameCapabilities.readsNdsStory(TransferGame.LOST_EVOLUTION))
        assertTrue(TransferGameCapabilities.hasNativeWriter(TransferGame.LOST_EVOLUTION))
        assertTrue(TransferGameCapabilities.hasWiredWriter(TransferGame.LOST_EVOLUTION))
        assertEquals(NdsStoryProfiles.LOST_EVOLUTION,
            TransferGameCapabilities.writerProfile(TransferGame.LOST_EVOLUTION)?.profile)
    }

    @Test fun nativeSendDestinationsFollowEachLayoutsOwnContainers() {
        val worldDs = TransferGameCapabilities.sendDestinations(TransferGame.WORLD_DS)
        assertEquals(listOf(com.tamerslab.gamesave.SaveContainer.PARTY,
            com.tamerslab.gamesave.SaveContainer.BANK), worldDs)
        assertFalse(com.tamerslab.gamesave.SaveContainer.FARM in worldDs)
        val le = TransferGameCapabilities.sendDestinations(TransferGame.LOST_EVOLUTION)
        assertEquals(com.tamerslab.gamesave.SaveContainer.FARM, le.first())
        assertTrue(com.tamerslab.gamesave.SaveContainer.PARTY in le)
        val ts = TransferGameCapabilities.sendDestinations(TransferGame.TIME_STRANGER)
        assertEquals(listOf(com.tamerslab.gamesave.SaveContainer.PARTY,
            com.tamerslab.gamesave.SaveContainer.BANK), ts)
        val cs = TransferGameCapabilities.sendDestinations(TransferGame.CYBER_SLEUTH)
        assertTrue(com.tamerslab.gamesave.SaveContainer.PARTY in cs)
        assertTrue(com.tamerslab.gamesave.SaveContainer.BANK in cs)
        assertTrue(com.tamerslab.gamesave.SaveContainer.FARM in cs)
    }

    @Test fun unregisteredTitleEntriesStayShellsButPcStoryTitlesAreWired() {
        assertFalse(TransferGameCapabilities.readsNdsStory(TransferGame.SUPER_XROS_WARS_BLUE))
        assertFalse(TransferGameCapabilities.readsStorySave(TransferGame.SUPER_XROS_WARS_BLUE))
        assertFalse(TransferGameCapabilities.hasNativeWriter(TransferGame.SUPER_XROS_WARS_BLUE))
        for (game in listOf(TransferGame.TIME_STRANGER, TransferGame.CYBER_SLEUTH)) {
            assertTrue(TransferGameCapabilities.readsStorySave(game))
            assertTrue(TransferGameCapabilities.hasNativeWriter(game))
            assertTrue(TransferGameCapabilities.hasWiredWriter(game))
            assertTrue(TransferGameCapabilities.hasWiredMover(game))
            assertTrue(TransferGameCapabilities.sendDestinations(game).isNotEmpty())
        }
        // The NDS-only writer-profile accessor stays null for the PC/console titles.
        assertNull(TransferGameCapabilities.writerProfile(TransferGame.TIME_STRANGER))
        assertNull(TransferGameCapabilities.writerProfile(TransferGame.CYBER_SLEUTH))
    }

    @Test fun observationsAreClassifiedByTheirFullProfileTriple() {
        val worldDs = NdsStoryProfiles.WORLD_DS
        assertTrue(TransferGameCapabilities.isNdsStory(observation(worldDs.gameId, worldDs.formatProfile)))
        assertTrue(TransferGameCapabilities.isNdsStoryBinding(worldDs.gameId, worldDs.formatProfile))
        assertFalse(TransferGameCapabilities.isNdsStory(observation(worldDs.gameId, "not-the-world-ds-profile")))
        assertFalse(TransferGameCapabilities.isNdsStory(observation(worldDs.gameId, worldDs.formatProfile, codec = 2)))
        assertFalse(TransferGameCapabilities.isNdsStoryBinding(worldDs.gameId, "not-the-world-ds-profile"))
        val ds2 = NdsStoryProfiles.DAWN_DUSK
        assertTrue(TransferGameCapabilities.isNdsStory(observation(ds2.gameId, ds2.formatProfile)))
        assertTrue(TransferGameCapabilities.isNdsStoryBinding(ds2.gameId, ds2.formatProfile))
        val le = NdsStoryProfiles.LOST_EVOLUTION
        assertTrue(TransferGameCapabilities.isNdsStory(observation(le.gameId, le.formatProfile)))
        assertTrue(TransferGameCapabilities.isNdsStoryBinding(le.gameId, le.formatProfile))
    }
}
