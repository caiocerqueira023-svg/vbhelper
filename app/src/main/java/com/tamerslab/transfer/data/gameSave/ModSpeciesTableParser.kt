package com.tamerslab.transfer.data.gameSave

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive

/** One native species id/name pair recovered from a mod's species list. */
data class ModSpeciesTableEntry(val nativeSpeciesId: Long, val name: String)

/**
 * Reads a mod author's species list without requiring a fixed export format. Accepted inputs:
 *
 *  * JSON array of objects (`{"id":94221,"name":"HeavyLeomon"}` or the same with `speciesId`,
 *    `species_id`, `digimon_id`, `displayName`, `speciesName`);
 *  * JSON array of `[id, name]` pairs;
 *  * JSON object keyed by id (`"94221":"HeavyLeomon"`) or by name (`"HeavyLeomon":94221`);
 *  * CSV/TSV with an id column and a name column (header names are detected), or `id,name` lines;
 *  * plain `id<TAB|,|;>name` / `name<TAB|,|;>id` lines.
 *
 * Invalid rows are skipped; a later row for the same id replaces the earlier name. The result is
 * bounded so a wrong file cannot exhaust memory.
 */
object ModSpeciesTableParser {
    private const val MAX_BYTES = 16 * 1024 * 1024
    private const val MAX_ENTRIES = 20_000
    private val idHeaders = setOf("id", "speciesid", "species", "digimonid", "digimon", "nativeid")
    private val nameHeaders = setOf("name", "displayname", "speciesname", "display", "title")

    fun parse(text: String): List<ModSpeciesTableEntry> {
        if (text.isBlank() || text.length > MAX_BYTES) return emptyList()
        val trimmed = text.removePrefix("\uFEFF").trim()
        return if (trimmed.startsWith("[") || trimmed.startsWith("{")) parseJson(trimmed) else parseLines(trimmed)
            .take(MAX_ENTRIES)
    }

    private fun parseJson(text: String): List<ModSpeciesTableEntry> = runCatching {
        val root = JsonParser.parseString(text)
        val found = LinkedHashMap<Long, String>()
        fun add(id: Long?, name: String?) {
            val clean = name?.trim().orEmpty()
            if (id != null && id in 1L..0xFFFF_FFFFL && clean.isNotEmpty()) found[id] = clean
        }
        fun readObject(obj: com.google.gson.JsonObject) {
            val id = listOf("id", "speciesId", "species_id", "digimon_id", "nativeId")
                .firstNotNullOfOrNull { key -> obj.get(key)?.let { primitiveLong(it) } }
            val name = listOf("name", "displayName", "speciesName", "display", "species_name")
                .firstNotNullOfOrNull { key -> obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString }
            add(id, name)
        }
        when {
            root.isJsonArray -> root.asJsonArray.forEach { element ->
                when {
                    element.isJsonObject -> readObject(element.asJsonObject)
                    element.isJsonArray -> {
                        val row = element.asJsonArray
                        if (row.size() >= 2) {
                            val first = primitiveLong(row[0])
                            val second = primitiveLong(row[1])
                            when {
                                first != null -> add(first, row[1].takeIf { it.isJsonPrimitive }?.asString)
                                second != null -> add(second, row[0].takeIf { it.isJsonPrimitive }?.asString)
                            }
                        }
                    }
                }
            }
            root.isJsonObject -> root.asJsonObject.entrySet().forEach { (key, value) ->
                when {
                    value.isJsonObject -> readObject(value.asJsonObject)
                    value.isJsonPrimitive -> {
                        val numericKey = key.trim().toLongOrNull()
                        val numericValue = primitiveLong(value)
                        when {
                            numericKey != null -> add(numericKey, value.asString)
                            numericValue != null -> add(numericValue, key)
                        }
                    }
                }
            }
        }
        found.map { (id, name) -> ModSpeciesTableEntry(id, name) }.take(MAX_ENTRIES)
    }.getOrElse { emptyList() }

    private fun parseLines(text: String): List<ModSpeciesTableEntry> {
        val rows = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { splitLine(it) }.toList()
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { normalizeHeader(it) }
        val idIndex = header.indexOfFirst { it in idHeaders }
        val nameIndex = header.indexOfFirst { it in nameHeaders }
        val body = if (idIndex >= 0 && nameIndex >= 0) rows.drop(1) else rows
        val found = LinkedHashMap<Long, String>()
        for (row in body) {
            val id: Long?
            val name: String?
            if (idIndex >= 0 && nameIndex >= 0) {
                id = row.getOrNull(idIndex)?.trim()?.toLongOrNull()
                name = row.getOrNull(nameIndex)?.trim()
            } else {
                // Without a header, accept "id,name" or "name,id"; numeric-looking names are rare.
                val first = row.getOrNull(0)?.trim()?.toLongOrNull()
                val second = row.getOrNull(1)?.trim()?.toLongOrNull()
                when {
                    first != null -> { id = first; name = row.getOrNull(1)?.trim() }
                    second != null -> { id = second; name = row.getOrNull(0)?.trim() }
                    else -> { id = null; name = null }
                }
            }
            if (id != null && id in 1L..0xFFFF_FFFFL && !name.isNullOrBlank()) found[id] = name
        }
        return found.map { (id, name) -> ModSpeciesTableEntry(id, name) }
    }

    private fun splitLine(line: String): List<String> {
        val delimiter = when {
            line.contains('\t') -> '\t'
            line.contains(';') -> ';'
            else -> ','
        }
        if (delimiter == ',' && line.contains('"')) {
            val cells = mutableListOf<String>()
            val cell = StringBuilder()
            var quoted = false
            for (character in line) {
                when {
                    character == '"' -> quoted = !quoted
                    character == delimiter && !quoted -> { cells += cell.toString(); cell.setLength(0) }
                    else -> cell.append(character)
                }
            }
            cells += cell.toString()
            return cells
        }
        return line.split(delimiter)
    }

    private fun normalizeHeader(value: String): String =
        value.trim().trim('"').lowercase().filter { it.isLetterOrDigit() }

    private fun primitiveLong(element: JsonElement): Long? {
        if (!element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        if (primitive.isNumber) return primitive.asLong
        return (primitive as? JsonPrimitive)?.asString?.trim()?.toLongOrNull()
    }
}
