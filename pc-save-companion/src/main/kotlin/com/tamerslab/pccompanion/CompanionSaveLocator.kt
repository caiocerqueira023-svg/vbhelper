package com.tamerslab.pccompanion

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory

/**
 * Finds the usual Digimon Story save folders without asking the player to type paths.
 *
 * The standard Cyber Sleuth Complete Edition Steam folder is deterministic. Time Stranger can be
 * installed anywhere, so common game-library roots are scanned a few levels deep for a
 * `gamedata/savedata` pair. Explicit `--save-dir` arguments always win; this is only a convenience.
 */
object CompanionSaveLocator {
    fun detect(home: Path = Path.of(System.getProperty("user.home")),
        localAppData: Path? = System.getenv("LOCALAPPDATA")?.let(Path::of),
        roots: List<Path> = Path.of("").toAbsolutePath().root?.let { listOf(it) }.orEmpty()): List<Path> {
        val found = linkedSetOf<Path>()
        localAppData?.resolve("BANDAI NAMCO Entertainment/Digimon Story Cyber Sleuth Complete Edition/Saved/SaveGames")
            ?.takeIf { it.isDirectory() }?.let { found.add(it.toRealPath()) }
        home.resolve("AppData/Local/BANDAI NAMCO Entertainment/Digimon Story Cyber Sleuth Complete Edition/Saved/SaveGames")
            .takeIf { it.isDirectory() }?.let { found.add(it.toRealPath()) }
        val libraries = mutableListOf<Path>()
        for (root in roots) {
            libraries.add(root.resolve("Games"))
            libraries.add(root.resolve("SteamLibrary/steamapps/common"))
            libraries.add(root.resolve("Program Files (x86)/Steam/steamapps/common"))
            libraries.add(root.resolve("Program Files/Steam/steamapps/common"))
            libraries.add(root.resolve("Steam/steamapps/common"))
            libraries.add(root.resolve("SteamLibrary/steamapps/common"))
        }
        libraries.add(home.resolve("Games"))
        libraries.add(home.resolve("Documents/Games"))
        for (library in libraries.distinct()) {
            if (!library.isDirectory()) continue
            runCatching {
                Files.walk(library, 5).use { stream ->
                    stream.filter { it.fileName?.toString().equals("savedata", ignoreCase = true) }
                        .filter { it.parent?.fileName?.toString().equals("gamedata", ignoreCase = true) }
                        .filter { Files.isDirectory(it) }
                        .limit(8)
                        .forEach { found.add(it.toRealPath()) }
                }
            }
        }
        return found.toList()
    }
}
