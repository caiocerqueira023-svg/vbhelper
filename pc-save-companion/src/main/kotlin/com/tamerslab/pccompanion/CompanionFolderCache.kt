package com.tamerslab.pccompanion

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory

/** Remembers the last folder selection so later launches skip the directory scan and prompt. */
object CompanionFolderCache {
    private const val FILE = "save-folders.txt"

    fun load(state: Path): List<Path> = runCatching {
        val file = state.resolve(FILE)
        if (!Files.isRegularFile(file)) return emptyList()
        Files.readAllLines(file).map { Path.of(it.trim()) }.filter { it.isDirectory() }
    }.getOrDefault(emptyList())

    fun save(state: Path, roots: List<Path>) {
        runCatching {
            Files.createDirectories(state)
            Files.write(state.resolve(FILE), roots.map { it.toAbsolutePath().normalize().toString() })
        }
    }
}
