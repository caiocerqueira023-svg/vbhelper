package com.tamerslab.transfer.data.gameSave

import com.tamerslab.species.CanonicalSpeciesCatalog
import com.tamerslab.species.CanonicalSpeciesDatabaseDto
import com.tamerslab.species.CanonicalSpeciesDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeciesNameResolverTest {
    private fun species(id: String, name: String, aliases: List<String> = emptyList()) =
        CanonicalSpeciesDto(id = id, name = name, aliases = aliases)

    private val catalog = CanonicalSpeciesCatalog(CanonicalSpeciesDatabaseDto(species = listOf(
        species("digimon.rosemonburstmode", "Rosemon: Burst Mode"),
        species("digimon.volcamon", "Volcamon"),
        species("digimon.agumonblack", "Agumon (Black)"),
        species("digimon.imperialdramonfightermode", "Imperialdramon(Fighter Mode)"),
        species("digimon.agumonburstmode", "Agumon(Burst Mode)"),
        species("digimon.agumon", "Agumon"),
    )))

    @Test fun resolvesExactNamesFirst() {
        assertEquals("digimon.agumon", SpeciesNameResolver.resolve(catalog, "Agumon")?.id)
    }

    @Test fun resolvesTimeStrangerBurstModeAbbreviation() {
        // The value stored in a Time Stranger save/table is "Rosemon BM".
        assertEquals("digimon.rosemonburstmode", SpeciesNameResolver.resolve(catalog, "Rosemon BM")?.id)
    }

    @Test fun resolvesOtherVanillaShortForms() {
        assertEquals("digimon.volcamon", SpeciesNameResolver.resolve(catalog, "Volcanomon")?.id)
        assertEquals("digimon.agumonblack", SpeciesNameResolver.resolve(catalog, "Agumon (Blk)")?.id)
        assertEquals("digimon.imperialdramonfightermode",
            SpeciesNameResolver.resolve(catalog, "Imperialdramon FM")?.id)
    }

    @Test fun expandsUnknownShortFormConservatively() {
        assertEquals("digimon.agumonburstmode", SpeciesNameResolver.resolve(catalog, "Agumon BM")?.id)
    }

    @Test fun ambiguousOrUnknownNamesStayUnresolved() {
        assertNull(SpeciesNameResolver.resolve(catalog, "Bogusmon"))
        assertNull(SpeciesNameResolver.resolve(catalog, ""))
    }
}
