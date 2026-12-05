package com.tamerslab.transfer.data.gameSave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModSpeciesRegistryTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun registry() = ModSpeciesRegistry(java.io.File(temporary.root, "mod-species.json"))

    @Test fun bindingSurvivesANewInstance() {
        val file = java.io.File(temporary.root, "mod-species.json")
        val first = ModSpeciesRegistry(file)
        assertTrue(first.registerOutbound("ts", "digimon.heavyleomon", 94221))
        assertEquals(94221L, first.outboundNativeId("ts", "digimon.heavyleomon"))

        val reloaded = ModSpeciesRegistry(file)
        assertEquals(94221L, reloaded.outboundNativeId("ts", "digimon.heavyleomon"))
        assertEquals(1, reloaded.bindings().size)
    }

    @Test fun invalidIdsAreRejectedAndNotPersisted() {
        val registry = registry()
        assertFalse(registry.registerOutbound("ts", "digimon.heavyleomon", 0))
        assertFalse(registry.registerOutbound("ts", "digimon.heavyleomon", -1))
        assertNull(registry.outboundNativeId("ts", "digimon.heavyleomon"))
    }

    @Test fun mappingsAreScopedPerGame() {
        val registry = registry()
        registry.registerOutbound("ts", "digimon.arkadimonultimate", 5000)
        registry.registerOutbound("cs", "digimon.arkadimonultimate", 900)
        assertEquals(5000L, registry.outboundNativeId("ts", "digimon.arkadimonultimate"))
        assertEquals(900L, registry.outboundNativeId("cs", "digimon.arkadimonultimate"))
        assertNull(registry.outboundNativeId("other", "digimon.arkadimonultimate"))
    }

    @Test fun namesSurviveANewInstanceAndAreScopedPerGame() {
        val file = java.io.File(temporary.root, "mod-species.json")
        val first = ModSpeciesRegistry(file)
        first.registerName("ts", 94221, "HeavyLeomon")
        assertEquals("HeavyLeomon", first.name("ts", 94221))
        assertEquals("HeavyLeomon", ModSpeciesRegistry(file).name("ts", 94221))
        assertNull(ModSpeciesRegistry(file).name("cs", 94221))
    }

    @Test fun forgetRemovesTheBinding() {
        val registry = registry()
        registry.registerOutbound("ts", "digimon.heavyleomon", 42)
        registry.forgetOutbound("ts", "digimon.heavyleomon")
        assertNull(registry.outboundNativeId("ts", "digimon.heavyleomon"))
    }

    @Test fun corruptFileFallsBackToEmptyInsteadOfCrashing() {
        val file = java.io.File(temporary.root, "mod-species.json")
        file.writeText("{not json", Charsets.UTF_8)
        val registry = ModSpeciesRegistry(file)
        assertNull(registry.outboundNativeId("ts", "digimon.heavyleomon"))
    }
}
