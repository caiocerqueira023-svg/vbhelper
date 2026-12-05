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

/** One name/ID pair read from the game save or from a mod's species table. */
data class ModSpeciesName(val gameId: String, val nativeSpeciesId: Long, val name: String)

/**
 * User-declared native species ids for Digimon added by a modded save (Cyber Sleuth / Time Stranger).
 *
 * Vanilla ids come from the shipped game tables. A mod changes or extends those tables, so the app
 * cannot infer the new id from its own data. The player can either write the id once or import the
 * mod's own name/id list; records already present in the destination save are discovered
 * automatically. The file is deliberately outside Room: it is user data, small and versioned
 * independently of the schema.
 */
class ModSpeciesRegistry(private val file: File, private val gson: Gson = GsonBuilder().setPrettyPrinting().create()) {
    private data class Payload(
        val schemaVersion: Int = 1,
        val outbound: Map<String, Long> = emptyMap(),
        val names: Map<String, String> = emptyMap(),
    )

    private val lock = Any()
    @Volatile private var payload: Payload = read()

    fun outboundNativeId(gameId: String, canonicalSpeciesId: String): Long? =
        payload.outbound[key(gameId, canonicalSpeciesId)]

    /** Binds a catalog species to the native id it uses in [gameId]; false when the id is invalid. */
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

    /** Remembers that [nativeSpeciesId] is called [name] in [gameId]'s mod table/save records. */
    fun registerName(gameId: String, nativeSpeciesId: Long, name: String): Boolean {
        val cleaned = name.trim()
        if (gameId.isBlank() || nativeSpeciesId !in 1L..0xFFFF_FFFFL || cleaned.isEmpty()) return false
        synchronized(lock) {
            payload = payload.copy(names = payload.names + (nameKey(gameId, nativeSpeciesId) to cleaned))
            write(payload)
        }
        return true
    }

    fun name(gameId: String, nativeSpeciesId: Long): String? =
        payload.names[nameKey(gameId, nativeSpeciesId)]

    /** Every known native id/name pair for [gameId], for automatic name matching. */
    fun names(gameId: String): List<ModSpeciesName> = payload.names.mapNotNull { (key, name) ->
        val separator = key.indexOf('|')
        if (separator <= 0) return@mapNotNull null
        val id = key.substring(separator + 1).toLongOrNull() ?: return@mapNotNull null
        if (key.substring(0, separator) != gameId) return@mapNotNull null
        ModSpeciesName(gameId, id, name)
    }.sortedBy { it.nativeSpeciesId }

    fun bindings(): List<ModSpeciesBinding> = payload.outbound.mapNotNull { (key, id) ->
        val separator = key.indexOf('|')
        if (separator <= 0) null else ModSpeciesBinding(key.substring(0, separator),
            key.substring(separator + 1), id)
    }.sortedWith(compareBy({ it.gameId }, { it.canonicalSpeciesId }))

    private fun key(gameId: String, canonicalSpeciesId: String) = "$gameId|$canonicalSpeciesId"

    private fun nameKey(gameId: String, nativeSpeciesId: Long) = "$gameId|$nativeSpeciesId"

    private fun read(): Payload = runCatching {
        if (!file.isFile) return@runCatching Payload()
        val root = JsonParser.parseString(file.readText(Charsets.UTF_8)).asJsonObject
        val outbound = buildMap {
            root.getAsJsonObject("outbound")?.entrySet().orEmpty().forEach { (key, value) ->
                val id = runCatching { value.asLong }.getOrNull()
                if (key.contains('|') && id != null && id in 1L..0xFFFF_FFFFL) put(key, id)
            }
        }
        val names = buildMap {
            root.getAsJsonObject("names")?.entrySet().orEmpty().forEach { (key, value) ->
                val name = runCatching { value.asString }.getOrNull()?.trim()
                val separator = key.indexOf('|')
                val id = if (separator > 0) key.substring(separator + 1).toLongOrNull() else null
                if (separator > 0 && id != null && !name.isNullOrEmpty()) put(key, name)
            }
        }
        Payload(outbound = outbound, names = names)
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
