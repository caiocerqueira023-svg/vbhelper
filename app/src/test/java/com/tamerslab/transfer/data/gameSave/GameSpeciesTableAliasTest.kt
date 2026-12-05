package com.tamerslab.transfer.data.gameSave

import com.tamerslab.species.CanonicalSpeciesCatalog
import com.tamerslab.species.CanonicalSpeciesDatabaseDto
import com.tamerslab.species.CanonicalSpeciesDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** The real shipped game tables plus the alias resolver used by the save screens. */
class GameSpeciesTableAliasTest {
    private val catalog = CanonicalSpeciesCatalog(CanonicalSpeciesDatabaseDto(species = listOf(
        CanonicalSpeciesDto("digimon.rosemonburstmode", "Rosemon: Burst Mode"),
        CanonicalSpeciesDto("digimon.agumonblack", "Agumon (Black)"),
        CanonicalSpeciesDto("digimon.volcamon", "Volcamon"),
        CanonicalSpeciesDto("digimon.ryudamon", "Ryudamon"),
        CanonicalSpeciesDto("digimon.heavyleomon", "Heavy Leomon"),
        CanonicalSpeciesDto("digimon.devidramon", "Devidramon"),
    )))

    @Test fun timeStrangerResolvesBurstModeShortName() {
        val table = TimeStrangerSpeciesTable.load()
        assertEquals("digimon.rosemonburstmode", table.canonicalId(779, catalog))
        assertEquals(779L, table.nativeId(catalog.speciesById.getValue("digimon.rosemonburstmode"), catalog))
    }

    @Test fun cyberSleuthResolvesBlackAgumonShortName() {
        val table = CyberSleuthSpeciesTable.load()
        assertEquals("digimon.agumonblack", table.canonicalId(143, catalog))
        assertEquals(143L, table.nativeId(catalog.speciesById.getValue("digimon.agumonblack"), catalog))
    }

    @Test fun bundledUltimateDigimonPackIdsResolveWithoutTyping() {
        val table = CyberSleuthSpeciesTable.load()
        assertEquals(331L, table.nativeId(catalog.speciesById.getValue("digimon.heavyleomon"), catalog))
        assertEquals("digimon.heavyleomon", table.canonicalId(331, catalog))
        assertEquals("Devidramon", table.name(234))
    }

    @Test fun knownNameAlsoStillResolvesThroughTheTable() {
        val table = TimeStrangerSpeciesTable.load()
        assertEquals("digimon.ryudamon", table.canonicalId(190, catalog))
    }
}
