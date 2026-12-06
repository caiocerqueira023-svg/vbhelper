package com.tamerslab.pccompanion

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

/**
 * Resolves the folder typed (or dragged) into the companion console. A blank line accepts the
 * detected folders; a number selects one of them; a file path uses its parent folder so dragging a
 * `0001.bin` or `SaveGames` child still works.
 */
object CompanionSaveChoice {
    fun resolve(detected: List<Path>, input: String?): List<Path>? {
        val cleaned = input?.trim()?.trim('"', '\'', ' ')
        if (cleaned.isNullOrEmpty()) return detected.ifEmpty { null }
        detected.getOrNull(cleaned.toIntOrNull()?.minus(1) ?: -1)?.let { return listOf(it) }
        val path = runCatching { Path.of(cleaned).toAbsolutePath().normalize() }.getOrNull() ?: return null
        return when {
            path.isDirectory() -> listOf(path)
            path.isRegularFile() -> path.parent?.takeIf { Files.isDirectory(it) }?.let { listOf(it) }
            else -> null
        }
    }
}
