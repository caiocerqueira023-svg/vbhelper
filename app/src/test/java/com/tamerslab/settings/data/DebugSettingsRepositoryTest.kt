package com.tamerslab.settings.data

import org.junit.Assert.*
import org.junit.Test

class DebugSettingsRepositoryTest {
    private fun repository(
        values: MutableMap<String, Boolean> = mutableMapOf(),
        stringValues: MutableMap<String, String> = mutableMapOf(),
    ) = DebugSettingsRepository(
        readBoolean = { key, fallback -> values[key] ?: fallback },
        writeBoolean = { key, value -> values[key] = value },
        readString = { key, fallback -> stringValues[key] ?: fallback },
        writeString = { key, value ->
            if (value == null) stringValues.remove(key) else stringValues[key] = value
        }
    )

    @Test fun legacyInstantScanDoesNotEnableDebugOrChangeNormalRewards() {
        val settings = repository(mutableMapOf("debug_instant_digimon_scan" to true))
        assertFalse(settings.state.value.enabled)
        assertEquals(20, settings.state.value.percentagePerDefeat)
        assertFalse(settings.state.value.allowAnyDistance)
    }

    @Test fun testOverridesRequireAnExplicitMasterOptIn() {
        val settings = repository()
        settings.setInstantScan(true)
        settings.setAnyDistance(true)
        assertEquals(20, settings.state.value.percentagePerDefeat)
        assertFalse(settings.state.value.allowAnyDistance)
        settings.setEnabled(true)
        assertEquals(20, settings.state.value.percentagePerDefeat)
        settings.setInstantScan(true)
        settings.setAnyDistance(true)
        assertEquals(100, settings.state.value.percentagePerDefeat)
        assertTrue(settings.state.value.allowAnyDistance)
    }

    @Test fun disablingRevokesOverridesImmediatelyAndReenableDoesNotRestoreDistanceBypass() {
        val settings = repository()
        settings.setEnabled(true)
        settings.setInstantScan(true)
        settings.setAnyDistance(true)
        settings.setEnabled(false)
        assertFalse(settings.state.value.enabled)
        assertFalse(settings.state.value.allowAnyDistance)
        assertEquals(20, settings.state.value.percentagePerDefeat)
        settings.setEnabled(true)
        assertFalse(settings.state.value.allowAnyDistance)
    }

    @Test fun restartPreservesExplicitSettingsButNeverRestoresAnActiveDistanceOverride() {
        val values = mutableMapOf<String, Boolean>()
        val first = repository(values)
        first.setEnabled(true)
        first.setInstantScan(true)
        first.setAnyDistance(true)
        val restarted = repository(values)
        assertTrue(restarted.state.value.enabled)
        assertEquals(100, restarted.state.value.percentagePerDefeat)
        assertFalse(restarted.state.value.allowAnyDistance)
    }

    // ---- TEMPORARY debug-only DigiFarm island placeholder (games research, 2026-12-05) ----------

    @Test fun shippedIslandIsTheDefaultAndStaysActiveWhenDebugIsOff() {
        val settings = repository()
        assertEquals(DebugFarmIsland.DEFAULT, settings.farmIsland)
        assertNull(settings.state.value.farmIslandAsset)
        settings.setFarmIsland(DebugFarmIsland.CS_ISLAND_1)
        // Debug is off: the placeholder write is ignored, so the farm keeps the shipped island.
        assertEquals(DebugFarmIsland.DEFAULT, settings.farmIsland)
        assertNull(settings.state.value.farmIslandAsset)
    }

    @Test fun debugSelectsPlaceholderAndExposesOnlyKnownAssetPaths() {
        val settings = repository()
        settings.setEnabled(true)
        settings.setFarmIsland(DebugFarmIsland.CS_ISLAND_3)
        assertEquals(DebugFarmIsland.CS_ISLAND_3, settings.farmIsland)
        assertEquals("digifarm/cs_islands/cs_island_03.glb", settings.state.value.farmIslandAsset)
        settings.setFarmIsland(DebugFarmIsland.DEFAULT)
        assertNull(settings.state.value.farmIslandAsset)
        assertEquals(
            listOf(
                "digifarm/cs_islands/cs_island_01.glb",
                "digifarm/cs_islands/cs_island_02.glb",
                "digifarm/cs_islands/cs_island_03.glb",
                "digifarm/cs_islands/cs_island_04.glb",
                "digifarm/cs_islands/cs_island_05.glb",
            ),
            DebugFarmIsland.entries.filter { it.isPlaceholder }.mapNotNull { it.runtimeAsset },
        )
    }

    @Test fun placeholderSelectionSurvivesRestartButNotDebugRevocation() {
        val values = mutableMapOf<String, Boolean>()
        val strings = mutableMapOf<String, String>()
        val first = repository(values, strings)
        first.setEnabled(true)
        first.setFarmIsland(DebugFarmIsland.CS_ISLAND_5)
        assertEquals("cs_island_5", strings["debug_farm_island"])
        val restarted = repository(values, strings)
        assertTrue(restarted.state.value.enabled)
        assertEquals(DebugFarmIsland.CS_ISLAND_5, restarted.farmIsland)
        // Turning the master Debug switch off restores the shipped island and forgets the choice.
        restarted.setEnabled(false)
        assertEquals(DebugFarmIsland.DEFAULT, restarted.farmIsland)
        assertNull(strings["debug_farm_island"])
        val afterRestart = repository(values, strings)
        assertFalse(afterRestart.state.value.enabled)
        assertEquals(DebugFarmIsland.DEFAULT, afterRestart.farmIsland)
        assertNull(afterRestart.state.value.farmIslandAsset)
    }

    @Test fun unknownPersistedIslandFallsBackToTheShippedIsland() {
        val strings = mutableMapOf("debug_farm_island" to "cs_island_99")
        val settings = repository(stringValues = strings)
        assertEquals(DebugFarmIsland.DEFAULT, settings.farmIsland)
        settings.setEnabled(true)
        assertNull(settings.state.value.farmIslandAsset)
    }
}
