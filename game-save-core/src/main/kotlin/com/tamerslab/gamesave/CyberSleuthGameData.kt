package com.tamerslab.gamesave

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.InputStreamReader

/**
 * Read-only shipped game data for Digimon Story: Cyber Sleuth / Hacker's Memory (Complete Edition),
 * recovered from the retail PC data (`DSDB.steam.mvgl` -> `data` MBE tables, MVGLTools CSV output):
 *
 *  * [name] / [skillName] come from the community save editor's names tables
 *    (`analysis/cs-sleuth/species.json`, `skills.json`) and are display fallbacks only. The table has
 *    366 obtainable names, so a stored species id outside it is a diagnostic note, never a rejection.
 *  * [species] / [createdTotals] / [expForLevel] come from the game's own parameter tables
 *    (`digimon_farm_para`, `digimon_common_para`, `lvup_para`, `experience_table`) exported by
 *    `analysis/cs-sleuth/tools/extract_game_tables.py`. They describe how the retail game derives a
 *    Digimon's stats at a level:
 *
 *        stored = base / 100 + growth * (level - 1) / 100
 *        displayed HP = stored * 10, other displayed stats = stored
 *
 *    This was validated against every owned record of a real PC save (see the core tests); creation
 *    uses it so a first-time transfer produces the same values the game itself would show.
 *
 * 0 = `(None)` and 65535 = `(Empty)` are format sentinels. Unknown/modded ids never throw and simply
 * fall back to caller-supplied values.
 */
object CyberSleuthGameData {
    const val NAMES_RESOURCE = "/com/tamerslab/gamesave/cyber_sleuth_data.json"
    const val STATS_RESOURCE = "/com/tamerslab/gamesave/cyber_sleuth_stats.json"
    const val MOD_SPECIES_RESOURCE = "/com/tamerslab/gamesave/cyber_sleuth_mod_species.json"

    /** One playable species' retail parameters. */
    class Species internal constructor(
        val id: Long,
        /** Stored table values: HP, SP, ATK, DEF, INT, SPD (all multiples of 100). */
        val base: IntArray,
        val growthType: Int,
        val expCurve: Int,
        val maxLevel: Int,
        val memoryCost: Int,
        val stage: Int,
        val element: Int,
        val type: Int,
    ) {
        fun createdTotals(level: Int, growth: Map<Int, IntArray>): IntArray {
            val l = level.coerceIn(1, 99)
            val row = growth[growthType] ?: ZERO_GROWTH
            fun gain(index: Int): Int = row[index] * (l - 1) / 100
            fun stored(index: Int): Int = base[index] / 100 + gain(index)
            return intArrayOf(stored(0) * 10, stored(1), stored(2), stored(3), stored(4), stored(5))
        }

        private companion object {
            val ZERO_GROWTH = IntArray(6)
        }
    }

    class Names internal constructor(val species: Map<Long, String>, val skills: Map<Long, String>)

    class Stats internal constructor(
        val species: Map<Long, Species>,
        val growth: Map<Int, IntArray>,
        val expCurves: Map<Int, IntArray>,
    )

    @Volatile private var names: Names? = null
    @Volatile private var stats: Stats? = null
    @Volatile private var modSpecies: Map<Long, String>? = null

    fun load(): Names = names ?: synchronized(this) { names ?: parseNames().also { names = it } }

    fun loadStats(): Stats = stats ?: synchronized(this) { stats ?: parseStats().also { stats = it } }

    /** Native ids and English names added by the bundled UltimateDigimonPack table. */
    fun loadModSpecies(): Map<Long, String> = modSpecies ?: synchronized(this) {
        modSpecies ?: parseModSpecies().also { modSpecies = it }
    }

    fun name(id: Long): String? = load().species[id]

    /** A bundled mod table name, used only when the retail name table has no entry. */
    fun modName(id: Long): String? = loadModSpecies()[id]

    fun skillName(id: Long): String? = load().skills[id]

    fun isKnownSpecies(id: Long): Boolean = load().species.containsKey(id)

    /** The format's own sentinels (0 = none, 65535 = empty) are known, not unknown/modded species. */
    fun isKnownSpeciesId(id: Long): Boolean = id == 0L || id == 65535L || isKnownSpecies(id)

    /** Retail parameters for a species, or null for ids outside the shipped table (mods/unknown). */
    fun species(id: Long): Species? = loadStats().species[id]

    fun maxLevel(id: Long): Int? = species(id)?.maxLevel?.takeIf { it in 1..99 }

    /** The level a record of [id] can actually reach in the retail game. */
    fun cappedLevel(id: Long, level: Int): Int = minOf(level.coerceIn(1, 99), maxLevel(id) ?: 99)

    /**
     * Displayed stat totals at [level] (`hp, sp, atk, def, int, spd`) exactly as the game derives
     * them, or null when the species is not in the shipped table.
     */
    fun createdTotals(speciesId: Long, level: Int): IntArray? {
        val species = species(speciesId) ?: return null
        return species.createdTotals(level, loadStats().growth)
    }

    /** The EXP threshold for [level] on this species' curve, or null for an unknown species/curve. */
    fun expForLevel(speciesId: Long, level: Int): Long? {
        val species = species(speciesId) ?: return null
        val curve = loadStats().expCurves[species.expCurve] ?: return null
        val index = level.coerceIn(1, 99) - 1
        return curve.getOrNull(index)?.toLong()
    }

    /** Growth-type row (stored HUNDREDS, i.e. gains after 100 levels) for a species. */
    fun growthRow(speciesId: Long): IntArray? = species(speciesId)?.let { loadStats().growth[it.growthType] }

    private fun parseNames(): Names {
        val root = parseResource(NAMES_RESOURCE)
        fun table(name: String): Map<Long, String> = buildMap {
            for (element in root.getAsJsonArray(name)) {
                val row = element.asJsonObject
                put(row.get("id").asLong, row.get("name").asString)
            }
        }
        return Names(table("species"), table("skills"))
    }

    private fun parseModSpecies(): Map<Long, String> {
        val root = runCatching { parseResource(MOD_SPECIES_RESOURCE) }.getOrNull() ?: return emptyMap()
        val array = root.getAsJsonArray("species") ?: return emptyMap()
        return buildMap {
            for (element in array) {
                val row = element.asJsonObject
                put(row.get("id").asLong, row.get("name").asString)
            }
        }
    }

    private fun parseStats(): Stats {
        val root = parseResource(STATS_RESOURCE)
        val species = buildMap {
            for (element in root.getAsJsonArray("species")) {
                val row = element.asJsonObject
                val base = row.getAsJsonArray("base").map { it.asInt }.toIntArray()
                require(base.size == 6) { "Cyber Sleuth species base stats must have six entries" }
                put(row.get("id").asLong, Species(
                    id = row.get("id").asLong,
                    base = base,
                    growthType = row.get("growthType").asInt,
                    expCurve = row.get("curve").asInt,
                    maxLevel = row.get("maxLevel").asInt,
                    memoryCost = row.get("memory").asInt,
                    stage = row.get("stage").asInt,
                    element = row.get("element").asInt,
                    type = row.get("type").asInt,
                ))
            }
        }
        val growth = buildMap {
            for ((key, value) in root.getAsJsonObject("growth").entrySet()) {
                put(key.toInt(), value.asJsonArray.map { it.asInt }.toIntArray())
            }
        }
        val curves = buildMap {
            for ((key, value) in root.getAsJsonObject("expCurves").entrySet()) {
                put(key.toInt(), value.asJsonArray.map { it.asInt }.toIntArray())
            }
        }
        return Stats(species, growth, curves)
    }

    private fun parseResource(path: String): JsonObject {
        val stream = CyberSleuthGameData::class.java.getResourceAsStream(path)
            ?: throw IllegalStateException("Shipped Cyber Sleuth data is missing: $path")
        return InputStreamReader(stream, Charsets.UTF_8).use { JsonParser.parseReader(it).asJsonObject }
    }
}
