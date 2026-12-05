package com.tamerslab.gamesave

import com.google.gson.JsonParser
import java.io.InputStreamReader

/**
 * Default movesets for Cyber Sleuth species, used when a brand-new record is created.
 *
 * The game does not derive moves from the level: a freshly captured/raised Digimon has its special
 * move(s), its support skill and every level-unlocked table move copied into the learned pool, and
 * the first six learned entries are the equipped moves. A created record with all move slots empty
 * (the previous behaviour) is structurally valid but the game crashes when its move screen opens.
 *
 * Data comes from the game's own `digimon_farm_para` table (retail + the bundled UltimateDigimonPack
 * 5.7 additions), with symbolic skill references resolved through the SimpleDS softcode cache.
 */
object CyberSleuthMovesetData {
    const val RESOURCE = "/com/tamerslab/gamesave/cyber_sleuth_movesets.json"

    data class Move(val id: Long, val level: Int)
    data class MoveSet(
        val supportSkill: Int,
        val equipSlots: Int,
        val specialMoves: List<Long>,
        val learnedMoves: List<Move>,
    )

    @Volatile private var cache: Map<Long, MoveSet>? = null

    fun forSpecies(speciesId: Long): MoveSet? = load()[speciesId]

    private fun load(): Map<Long, MoveSet> = cache ?: synchronized(this) {
        cache ?: parse().also { cache = it }
    }

    private fun parse(): Map<Long, MoveSet> = runCatching {
        val stream = CyberSleuthMovesetData::class.java.getResourceAsStream(RESOURCE) ?: return emptyMap()
        stream.use { input ->
            val root = JsonParser.parseReader(InputStreamReader(input, Charsets.UTF_8)).asJsonObject
            val result = LinkedHashMap<Long, MoveSet>()
            for (element in root.getAsJsonArray("species")) {
                val row = element.asJsonObject
                val learned = row.getAsJsonArray("learnedMoves")?.map { item ->
                    val move = item.asJsonObject
                    Move(move.get("id").asLong, move.get("level").asInt)
                }.orEmpty()
                result[row.get("id").asLong] = MoveSet(
                    supportSkill = row.get("supportSkill")?.asInt ?: 0,
                    equipSlots = (row.get("equipSlots")?.asInt ?: 0).coerceIn(0, 255),
                    specialMoves = row.getAsJsonArray("specialMoves")?.map { it.asLong }.orEmpty(),
                    learnedMoves = learned,
                )
            }
            result
        }
    }.getOrElse { emptyMap() }
}
