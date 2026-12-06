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
    var rotate = false
    var allowWrite = true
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
            "--port" -> port = value().toInt().also { require(it in 1..65535) }
            "--rotate-pairing" -> rotate = true
            "--read-only" -> allowWrite = false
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
        roots += CompanionSaveLocator.detect()
        if (roots.isEmpty()) {
            error("No Digimon Story save folder was found. Pass --save-dir \"<save folder>\" once.")
        }
        println("Detected save folders:")
        roots.forEach { println("  $it") }
    }
    val identity = CompanionIdentity.load(state, rotate)
    val server = ReadOnlyCompanionServer(identity, roots, port, allowWrites = allowWrite,
        backupDirectory = state.resolve("save-backups"),
        gameProcessNames = GameProcessGuard.DEFAULT_PROCESSES + gameProcesses)
    Runtime.getRuntime().addShutdownHook(Thread { server.close() })
    server.start()
    if (allowWrite) {
        println("Tamers Lab local companion: WRITE-ENABLED. Saves are backed up under ${state.resolve("save-backups")} before replacement.")
        println("Close the game before syncing; recognized running game processes block writes.")
    } else {
        println("Tamers Lab local companion: read-only saved files; no game writes or live-memory access.")
    }
    println("Paste one pairing link into Transfer on the phone. Pairing links grant read/write access; keep them private.")
    val addresses = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }.filter { it.address.size == 4 && CompanionProtocol.local(it) }
    for (address in addresses) println(CompanionPairing(identity.serverId, address.hostAddress, port, identity.pin, identity.token).link())
    if (addresses.isEmpty()) println("No local-network IPv4 address is available. Connect this PC to the phone's local network.")
    CountDownLatch(1).await()
}
