package com.tamerslab.gamesave

import com.google.gson.JsonParser
import java.io.InputStreamReader

/**
 * Read-only shipped game data for Digimon Story: Time Stranger, recovered from the community
 * datamine (ANAMNESIS save editor database, exported to one compact resource).
 *
 * It carries only what a native record needs: the game's own species ids/names, base stats,
 * growth curves, EXP curves and personality names. Nothing here is inferred from app values.
 */
class TimeStrangerGameData private constructor(
    val statOrder: List<String>,
    val personalities: Map<Int, String>,
    private val species: Map<Long, Species>,
    private val expCurves: Map<Int, IntArray>,
    private val growthCurves: Map<Int, Array<IntArray>>,
) {
    data class Species(
        val id: Long,
        val name: String,
        val stage: String,
        val attribute: String,
        val type: String,
        val growthType: Int,
        val expCurve: Int,
        val baseStats: IntArray,
    )

    fun species(id: Long): Species? = species[id]

    /** Every shipped species row (id order is not meaningful; ids are sparse). */
    fun speciesList(): List<Species> = species.values.toList()

    fun name(id: Long): String? = species[id]?.name

    fun isKnownSpecies(id: Long): Boolean = species.containsKey(id)

    fun baseStats(id: Long): IntArray? = species[id]?.baseStats?.copyOf()

    /** Total EXP needed to be at [level] on this species' own curve (level 1 = 0). */
    fun expForLevel(id: Long, level: Int): Long {
        val curve = species[id]?.expCurve ?: return 0L
        val row = expCurves[curve] ?: return 0L
        return row.getOrElse(level.coerceIn(1, 99)) { 0 }.toLong()
    }

    /** Cumulative growth (white stats) at [level] for this species, in statOrder. */
    fun growthForLevel(id: Long, level: Int): IntArray {
        val growthType = species[id]?.growthType ?: return IntArray(STAT_COUNT)
        val rows = growthCurves[growthType] ?: return IntArray(STAT_COUNT)
        val totals = IntArray(STAT_COUNT)
        for (at in 1..level.coerceIn(1, 99)) {
            val row = rows[at]
            for (i in 0 until STAT_COUNT) totals[i] += row[i]
        }
        return totals
    }

    /** Displayed base+growth stats for a freshly created Digimon at [level]. */
    fun createdStats(id: Long, level: Int): IntArray? {
        val base = baseStats(id) ?: return null
        val growth = growthForLevel(id, level)
        return IntArray(STAT_COUNT) { base[it] + growth[it] }
    }

    companion object {
        const val STAT_COUNT = 7
        const val RESOURCE = "/com/tamerslab/gamesave/time_stranger_data.json"

        @Volatile private var cached: TimeStrangerGameData? = null

        fun load(): TimeStrangerGameData = cached ?: synchronized(this) {
            cached ?: parse().also { cached = it }
        }

        private fun parse(): TimeStrangerGameData {
            val stream = TimeStrangerGameData::class.java.getResourceAsStream(RESOURCE)
                ?: throw IllegalStateException("Shipped Time Stranger species data is missing")
            val root = InputStreamReader(stream, Charsets.UTF_8).use { JsonParser.parseReader(it).asJsonObject }
            val statOrder = root.getAsJsonArray("statOrder").map { it.asString }
            val personalities = root.getAsJsonObject("personalities").entrySet()
                .associate { it.key.toInt() to it.value.asString }
            val species = mutableMapOf<Long, Species>()
            for (element in root.getAsJsonArray("species")) {
                val row = element.asJsonObject
                val base = row.getAsJsonArray("base").map { it.asInt }.toIntArray()
                val id = row.get("id").asLong
                species[id] = Species(
                    id = id,
                    name = row.get("name").asString,
                    stage = row.get("stage").asString,
                    attribute = row.get("attribute").asString,
                    type = row.get("type").asString,
                    growthType = row.get("growth").asInt,
                    expCurve = row.get("expCurve").asInt,
                    baseStats = base,
                )
            }
            val expCurves = mutableMapOf<Int, IntArray>()
            for ((key, value) in root.getAsJsonObject("expCurves").entrySet()) {
                val row = IntArray(100)
                value.asJsonArray.forEachIndexed { index, item -> if (index < 100) row[index] = item.asInt }
                expCurves[key.toInt()] = row
            }
            val growthCurves = mutableMapOf<Int, Array<IntArray>>()
            for ((key, value) in root.getAsJsonObject("growthCurves").entrySet()) {
                val rows = Array(100) { IntArray(STAT_COUNT) }
                value.asJsonArray.forEachIndexed { level, levelRow ->
                    if (level < 100) {
                        levelRow.asJsonArray.forEachIndexed { stat, item ->
                            if (stat < STAT_COUNT) rows[level][stat] = item.asInt
                        }
                    }
                }
                growthCurves[key.toInt()] = rows
            }
            return TimeStrangerGameData(statOrder, personalities, species, expCurves, growthCurves)
        }
    }
}
