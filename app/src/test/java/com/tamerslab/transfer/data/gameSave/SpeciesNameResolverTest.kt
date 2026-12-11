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
        species("digimon.agumonyukinokizuna", "Agumon -Yuki no Kizuna-",
            listOf("Agumon (Bond of Bravery)")),
        species("digimon.gabumonyujonokizuna", "Gabumon -Yujo no Kizuna-",
            listOf("Gabumon (Bond of Friendship)")),
        species("digimon.alphamon", "Alphamon"),
        species("digimon.omegamon", "Omegamon", listOf("Omnimon")),
        species("digimon.dukemon", "Dukemon", listOf("Gallantmon")),
        species("digimon.lordknightmon", "Lord Knightmon", listOf("Crusadermon", "LordKnightmon")),
        species("digimon.duftmon", "Duftmon", listOf("Leopardmon")),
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

    @Test fun resolvesBondFormsWithoutFallingBackToTheirBaseSpecies() {
        assertEquals("digimon.agumonyukinokizuna",
            SpeciesNameResolver.resolve(catalog, "Agumon (Bond of Courage)")?.id)
        assertEquals("digimon.gabumonyujonokizuna",
            SpeciesNameResolver.resolve(catalog, "Gabumon (Bond of Friendship)")?.id)
    }

    @Test fun resolvesCyberSleuthNxVariantsToTheirOwnIdentity() {
        assertEquals("digimon.alphamonnx", SpeciesNameResolver.resolve(catalog, "Alphamon NX")?.id)
        assertEquals("digimon.omegamonnx", SpeciesNameResolver.resolve(catalog, "Omnimon NX")?.id)
        assertEquals("digimon.dukemonnx", SpeciesNameResolver.resolve(catalog, "Gallantmon NX")?.id)
        assertEquals("digimon.lordknightmonnx", SpeciesNameResolver.resolve(catalog, "Crusadermon NX")?.id)
        assertEquals("digimon.duftmonnx", SpeciesNameResolver.resolve(catalog, "Leopardmon NX")?.id)
        assertEquals("Omnimon NX", SpeciesNameResolver.resolve(catalog, "Omnimon NX")?.name)
        // The base names keep their own identity instead of being swallowed by the variant.
        assertEquals("digimon.alphamon", SpeciesNameResolver.resolve(catalog, "Alphamon")?.id)
        assertEquals("digimon.omegamon", SpeciesNameResolver.resolve(catalog, "Omnimon")?.id)
    }

    @Test fun ambiguousOrUnknownNamesStayUnresolved() {
        assertNull(SpeciesNameResolver.resolve(catalog, "Bogusmon"))
        assertNull(SpeciesNameResolver.resolve(catalog, ""))
    }
}
