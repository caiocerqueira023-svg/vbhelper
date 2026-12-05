package com.tamerslab.transfer.data.gameSave

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.io.File

/** One user-declared mod species binding: catalog species -> native id in one game. */
data class ModSpeciesBinding(
    val gameId: String,
    val canonicalSpeciesId: String,
    val nativeSpeciesId: Long,
)

/**
 * User-declared native species ids for Digimon added by a modded save (Cyber Sleuth / Time Stranger).
 *
 * Vanilla ids come from the shipped game tables. A mod changes or extends those tables, so the app
 * cannot infer the new id; the player writes it once and every later send reuses it. The file is
 * deliberately outside Room: it is user data, small and versioned independently of the schema.
 */
class ModSpeciesRegistry(private val file: File, private val gson: Gson = GsonBuilder().setPrettyPrinting().create()) {
    private data class Payload(
        val schemaVersion: Int = 1,
        val outbound: Map<String, Long> = emptyMap(),
    )

    private val lock = Any()
    @Volatile private var payload: Payload = read()

    fun outboundNativeId(gameId: String, canonicalSpeciesId: String): Long? =
        payload.outbound[key(gameId, canonicalSpeciesId)]

    /** Binds a catalog species to the native id it uses in [gameId]; null when the id is invalid. */
    fun registerOutbound(gameId: String, canonicalSpeciesId: String, nativeSpeciesId: Long): Boolean {
        if (gameId.isBlank() || canonicalSpeciesId.isBlank()) return false
        if (nativeSpeciesId !in 1L..0xFFFF_FFFFL) return false
        synchronized(lock) {
            payload = payload.copy(outbound = payload.outbound + (key(gameId, canonicalSpeciesId) to nativeSpeciesId))
            write(payload)
        }
        return true
    }

    fun forgetOutbound(gameId: String, canonicalSpeciesId: String) {
        synchronized(lock) {
            val next = payload.outbound - key(gameId, canonicalSpeciesId)
            if (next == payload.outbound) return
            payload = payload.copy(outbound = next)
            write(payload)
        }
    }

    fun bindings(): List<ModSpeciesBinding> = payload.outbound.mapNotNull { (key, id) ->
        val separator = key.indexOf('|')
        if (separator <= 0) null else ModSpeciesBinding(key.substring(0, separator),
            key.substring(separator + 1), id)
    }.sortedWith(compareBy({ it.gameId }, { it.canonicalSpeciesId }))

    private fun key(gameId: String, canonicalSpeciesId: String) = "$gameId|$canonicalSpeciesId"

    private fun read(): Payload = runCatching {
        if (!file.isFile) return@runCatching Payload()
        val root = JsonParser.parseString(file.readText(Charsets.UTF_8)).asJsonObject
        val outbound = buildMap {
            root.getAsJsonObject("outbound")?.entrySet().orEmpty().forEach { (key, value) ->
                val id = runCatching { value.asLong }.getOrNull()
                if (key.contains('|') && id != null && id in 1L..0xFFFF_FFFFL) put(key, id)
            }
        }
        Payload(outbound = outbound)
    }.getOrElse { Payload() }

    private fun write(next: Payload) {
        val directory = file.parentFile
        if (directory != null && !directory.isDirectory) directory.mkdirs()
        val temporary = File(file.parentFile, "${file.name}.tmp")
        temporary.writeText(gson.toJson(next), Charsets.UTF_8)
        if (!temporary.renameTo(file)) {
            file.writeText(gson.toJson(next), Charsets.UTF_8)
            temporary.delete()
        }
    }
}
