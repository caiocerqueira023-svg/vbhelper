package com.tamerslab.navigation

import com.tamerslab.gamesave.CyberSleuthSaveReader
import com.tamerslab.gamesave.TimeStrangerSaveReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PcStoryGameCatalogTest {
    @Test fun decodedPcStoryIdsSelectTheirEntries() {
        assertEquals(TransferGame.TIME_STRANGER,
            TransferGameCatalog.identify(TimeStrangerSaveReader.GAME_ID, "0000.bin"))
        assertEquals(TransferGame.CYBER_SLEUTH,
            TransferGameCatalog.identify(CyberSleuthSaveReader.GAME_ID, "0000.bin"))
    }

    @Test fun fileNamesNeverUpgradeUnknownSavesButHintKnownTitles() {
        assertNull(TransferGameCatalog.identify(null, "save.bin"))
        assertEquals(TransferGame.TIME_STRANGER,
            TransferGameCatalog.identify(null, "Digimon Story Time Stranger.zip"))
        assertEquals(TransferGame.CYBER_SLEUTH,
            TransferGameCatalog.identify(null, "Digimon Story Cyber Sleuth Complete Edition"))
        assertNull(TransferGameCatalog.identify("unsupported_game", "Digimon Story Time Stranger"))
    }

    @Test fun titlesHavePresentationNames() {
        assertEquals(TransferGame.TIME_STRANGER, TransferGameCatalog.defaultTitleFor(TimeStrangerSaveReader.GAME_ID))
        assertEquals(TransferGame.CYBER_SLEUTH, TransferGameCatalog.defaultTitleFor(CyberSleuthSaveReader.GAME_ID))
    }
}
