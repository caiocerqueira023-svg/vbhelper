package com.tamerslab.settings.data

/**
 * TEMPORARY debug-only farm-island placeholder (added 2026-12-05, games research).
 *
 * The owner asked for the actual Digimon Story: Cyber Sleuth DigiFarm islands to stand in for the
 * shipped Digimon Links island in the Tamers Lab farm home, behind the master Debug switch only.
 *
 * The five Cyber Sleuth farms are five separate 3D field models in DSDB: `t3002f`..`t3006f`
 * (field `t30` subareas). They were decoded with the DSCS model reader, rescaled to the farm-home
 * world and exported as `digifarm/cs_islands/cs_island_01..05.glb` — island N is `t300N+1`.
 * This is placeholder/test content, not permanent product content — see
 * `analysis/cs-isle/REMOVAL.md` for the exact removal checklist.
 */
enum class DebugFarmIsland(val preferenceValue: String, val runtimeAsset: String?) {
    DEFAULT("default", null),
    CS_ISLAND_1("cs_island_1", "digifarm/cs_islands/cs_island_01.glb"),
    CS_ISLAND_2("cs_island_2", "digifarm/cs_islands/cs_island_02.glb"),
    CS_ISLAND_3("cs_island_3", "digifarm/cs_islands/cs_island_03.glb"),
    CS_ISLAND_4("cs_island_4", "digifarm/cs_islands/cs_island_04.glb"),
    CS_ISLAND_5("cs_island_5", "digifarm/cs_islands/cs_island_05.glb"),
    ;

    val isPlaceholder: Boolean get() = this != DEFAULT

    companion object {
        /** Unknown/stale preference values fall back to the shipped island instead of failing. */
        fun fromPreference(value: String?): DebugFarmIsland =
            entries.firstOrNull { it.preferenceValue == value } ?: DEFAULT
    }
}
