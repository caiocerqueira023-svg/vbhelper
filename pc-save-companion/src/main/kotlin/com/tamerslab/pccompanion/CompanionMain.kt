package com.tamerslab.pccompanion

import com.tamerslab.companionprotocol.CompanionPairing
import com.tamerslab.companionprotocol.CompanionProtocol
import java.net.NetworkInterface
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.Locale
import com.google.gson.Gson
import com.tamerslab.gamesave.WorldDsResearchInspector
import java.nio.file.Files

fun main(args: Array<String>) {
    if (args.firstOrNull() == "--inspect-world-ds") {
        require(args.size == 2) { "Usage: pc-save-companion --inspect-world-ds <persisted .sav or .dsv file>" }
        Files.newInputStream(Path.of(args[1])).use { WorldDsResearchInspector.inspect(it) }.summary().forEach(::println)
        return
    }
    val roots = mutableListOf<Path>()
    var state = Path.of(System.getProperty("user.home"), ".vbhelper-companion")
    var port = 7428
    var portExplicit = false
    var rotate = false
    var allowWrite = true
    var interactive = false
    var noPrompt = false
    var rediscover = false
    val gameProcesses = mutableSetOf<String>()
    var capture: String? = null
    var session = "controlled"
    var label: String? = null
    var expected = ControlledChange.BASELINE
    var comparison: Pair<String,String>? = null
    var index = 0
    fun value(): String { require(index < args.size) { "Missing option value" }; return args[index++] }
    while (index < args.size) {
        when (args[index++]) {
            "--save-dir" -> roots.add(Path.of(value()))
            "--state-dir" -> state = Path.of(value())
            "--port" -> { port = value().toInt().also { require(it in 1..65535) }; portExplicit = true }
            "--rotate-pairing" -> rotate = true
            "--read-only" -> allowWrite = false
            "--interactive" -> interactive = true
            "--no-prompt" -> noPrompt = true
            "--rediscover" -> rediscover = true
            "--game-process" -> gameProcesses.add(value().trim().lowercase(Locale.ROOT))
            "--capture" -> capture = value()
            "--session" -> session = value()
            "--label" -> label = value()
            "--expected" -> expected = ControlledChange.valueOf(value().uppercase(Locale.ROOT).replace('-', '_'))
            "--compare-captures" -> comparison = value() to value()
            else -> error("Usage: pc-save-companion --save-dir <authorized folder> [--state-dir <private folder>] [--port 7428] [--rotate-pairing] [--read-only] [--game-process <exe>]; or --capture <0001.bin> --session <id> --label <label> --expected <action>; or --compare-captures <before-label> <after-label> --session <id>; or --inspect-world-ds <save-file>")
        }
    }
    require(capture == null || comparison == null) { "Choose capture or comparison, not both" }
    val samples = ControlledSamples(state)
    capture?.let { source ->
        val captured = samples.capture(roots, session, requireNotNull(label) { "Capture requires --label" }, source, expected)
        println(Gson().toJson(captured))
        println("Private source copy captured; native identity/ownership remains unverified.")
        return
    }
    comparison?.let { (before, after) ->
        println(Gson().toJson(samples.compare(session, before, after)))
        println("Research evidence only: candidate matches, farm persistence and expected-action flags do not establish native identity or ownership.")
        return
    }
    if (roots.isEmpty()) {
        val cached = if (!rediscover) CompanionFolderCache.load(state) else emptyList()
        if (cached.isNotEmpty()) {
            roots += cached
            println("Using saved save folders (run with --rediscover to choose again):")
            roots.forEach { println("  $it") }
        }
    }
    if (roots.isEmpty()) {
        val detected = CompanionSaveLocator.detect()
        roots += if (interactive && !noPrompt) {
            chooseSaveFolders(detected) ?: run {
                println("No save folder selected. Run the companion again and choose your save folder.")
                return
            }
        } else detected
        if (roots.isEmpty()) {
            println("No Digimon Story save folder was found.")
            println("Run start-pc-companion.bat again and paste the save folder when prompted, or pass --save-dir \"<folder>\".")
            return
        }
        CompanionFolderCache.save(state, roots)
        println("Save folders:")
        roots.forEach { println("  $it") }
    }
    val instanceLock = CompanionInstanceLock.acquire(state)
    if (instanceLock == null) {
        println("Tamers Lab PC Companion is already running with this state folder.")
        println("Use the pairing link in that window, or close it before starting another instance.")
        return
    }
    val identity = CompanionIdentity.load(state, rotate)
    var server: ReadOnlyCompanionServer? = null
    var bindFailure: Exception? = null
    val candidates = if (portExplicit) listOf(port) else (port..minOf(65535, port + 9)).toList()
    for (candidate in candidates) {
        try {
            server = ReadOnlyCompanionServer(identity, roots, candidate, allowWrites = allowWrite,
                backupDirectory = state.resolve("save-backups"),
                gameProcessNames = GameProcessGuard.DEFAULT_PROCESSES + gameProcesses)
            break
        } catch (failure: java.net.BindException) {
            bindFailure = failure
        }
    }
    if (server == null) {
        instanceLock.close()
        println(if (portExplicit) {
            "Port $port is already in use. Close the program using it or pass --port <another port>."
        } else {
            "Could not open a local companion port. Another program may be using ports $port to ${candidates.last()}."
        })
        bindFailure?.message?.takeIf { it.isNotBlank() }?.let { println("Details: $it") }
        return
    }
    if (server.port != port) {
        println("Port $port was already in use; using ${server.port} instead. Paste the new link below.")
    }
    Runtime.getRuntime().addShutdownHook(Thread { server.close(); instanceLock.close() })
    server.start()
    if (allowWrite) {
        println("Tamers Lab local companion: WRITE-ENABLED. Saves are backed up under ${state.resolve("save-backups")} before replacement.")
        println("Close the game before syncing; recognized running game processes block writes.")
    } else {
        println("Tamers Lab local companion: read-only saved files; no game writes or live-memory access.")
    }
    val addresses = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }.filter { it.address.size == 4 && CompanionProtocol.local(it) }
    val links = addresses.map { address ->
        CompanionPairing(identity.serverId, address.hostAddress, server.port, identity.pin, identity.token).link()
    }
    links.firstOrNull()?.let { link ->
        println("Scan this QR code in the phone: Transfer > Connect local PC > Scan QR code.")
        CompanionQr.render(link).forEach(::println)
        println()
    }
    println("Pairing link (paste it if the QR scanner is unavailable):")
    links.forEach(::println)
    if (links.isEmpty()) println("No local-network IPv4 address is available. Connect this PC to the phone's local network.")
    CountDownLatch(1).await()
}

private fun chooseSaveFolders(detected: List<Path>): List<Path>? {
    repeat(3) {
        if (detected.isNotEmpty()) {
            println("Detected save folders:")
            detected.forEachIndexed { index, path -> println("  [${index + 1}] $path") }
        }
        print(if (detected.isEmpty())
            "Paste the save folder path (or drag the folder here, then press Enter): "
        else "Press Enter to use all detected folders, choose a number, or paste/drag another save folder: ")
        System.out.flush()
        val input = readlnOrNull()
        CompanionSaveChoice.resolve(detected, input)?.let { return it }
        println("That folder was not found. Try again.")
    }
    return detected.ifEmpty { null }
}
