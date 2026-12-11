package com.tamerslab.pccompanion

import com.tamerslab.companionprotocol.*
import com.tamerslab.gamesave.SaveDiscoveryPolicy
import com.tamerslab.gamesave.SaveReaderRegistry
import com.google.gson.Gson
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsParameters
import com.sun.net.httpserver.HttpsServer
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Local companion for Tamers Lab. Read-only by default. With `--allow-write` it accepts an
 * authenticated, hash-checked replacement of one authorized save file, creating a private backup
 * first and refusing while a recognized game process is running.
 */
class ReadOnlyCompanionServer(private val identity: CompanionIdentity, directories: List<Path>, port: Int = 7428,
    bindAddress: String = "0.0.0.0",
    private val allowWrites: Boolean = false,
    private val backupDirectory: Path? = null,
    private val gameProcessNames: Set<String> = GameProcessGuard.DEFAULT_PROCESSES,
    private val gameRunning: () -> Boolean = { GameProcessGuard.isRunning(gameProcessNames) },
) : AutoCloseable {
    private val roots = directories.map { it.toRealPath() }.distinct().also { require(it.isNotEmpty() && it.all { root -> Files.isDirectory(root) }) }
    private val executor = ThreadPoolExecutor(2, 4, 30, TimeUnit.SECONDS, ArrayBlockingQueue(32))
    private val server = HttpsServer.create(InetSocketAddress(bindAddress, port), 16)
    val port: Int get() = server.address.port

    init {
        server.httpsConfigurator = object : HttpsConfigurator(identity.ssl) {
            override fun configure(parameters: HttpsParameters) { parameters.setSSLParameters(identity.ssl.defaultSSLParameters) }
        }
        server.executor = executor
        server.createContext("/") { exchange ->
            try { handle(exchange) }
            catch (_: Exception) { runCatching { respond(exchange, 503, "Source unavailable".toByteArray()) } }
            finally { exchange.close() }
        }
    }

    fun start() = server.start()
    override fun close() { server.stop(0); executor.shutdownNow() }

    private data class Found(val id: String, val path: Path, val root: Path, val size: Long, val modifiedAt: Long)

    /**
     * Every request used to walk the save folders again, including the phone's five-second
     * connectivity probe, which made a listing and each save read I/O-bound. A very short cache
     * keeps the listing responsive without hiding a save the game just wrote.
     */
    private val discoveryLock = Any()
    private var discoveryCache: Pair<Long, Pair<List<Found>, Boolean>>? = null

    private fun invalidateDiscovery() { synchronized(discoveryLock) { discoveryCache = null } }

    private fun discover(): Pair<List<Found>, Boolean> {
        val now = System.nanoTime() / 1_000_000
        synchronized(discoveryLock) {
            discoveryCache?.takeIf { now - it.first <= DISCOVERY_TTL_MS }?.let { return it.second }
        }
        // Walk outside the lock so a slow disk never blocks the phone's connectivity probe behind it.
        val fresh = discoverFresh()
        synchronized(discoveryLock) { discoveryCache = System.nanoTime() / 1_000_000 to fresh }
        return fresh
    }

    private fun discoverFresh(): Pair<List<Found>, Boolean> {
        val found = mutableListOf<Found>()
        var visited = 0
        var truncated = false
        for (root in roots) {
            Files.walkFileTree(root, emptySet(), 5, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (++visited > 2000 || found.size >= 32) { truncated = true; return FileVisitResult.TERMINATE }
                    return if (dir != root && dir.fileName.toString().equals("backups", true)) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE
                }
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (++visited > 2000 || found.size >= 32) { truncated = true; return FileVisitResult.TERMINATE }
                    if (attrs.isRegularFile && SaveDiscoveryPolicy.isCandidate(file.fileName.toString(), attrs.size())) {
                        val real = file.toRealPath()
                        if (real.startsWith(root) && !Files.isSymbolicLink(file)) {
                            val id = CompanionProtocol.sha256("${identity.serverId}\u0000$root\u0000${root.relativize(real)}".toByteArray(Charsets.UTF_8))
                            found += Found(id, real, root, attrs.size(), attrs.lastModifiedTime().toMillis())
                        }
                    }
                    return FileVisitResult.CONTINUE
                }
            })
            if (truncated) break
        }
        return found to truncated
    }

    private fun handle(exchange: HttpExchange) {
        if (!CompanionProtocol.local(exchange.remoteAddress.address)) { respond(exchange, 403, "Local network only".toByteArray()); return }
        val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty().toByteArray(Charsets.UTF_8)
        if (!MessageDigest.isEqual(auth, "Bearer ${identity.token}".toByteArray(Charsets.UTF_8))) {
            respond(exchange, 401, "Pairing required".toByteArray()); return
        }
        if (exchange.requestURI.rawQuery != null) { respond(exchange, 400, "Invalid request".toByteArray()); return }
        val path = exchange.requestURI.path
        when (exchange.requestMethod) {
            "GET" -> handleRead(exchange, path)
            "PUT" -> handleWrite(exchange, path)
            else -> respond(exchange, 405, "Read or write only".toByteArray())
        }
    }

    private fun handleRead(exchange: HttpExchange, path: String) {
        val (sources, truncated) = discover()
        if (path == "/v1/sources") {
            val listing = CompanionListing(CompanionProtocol.VERSION, identity.serverId,
                sources.map { RemoteSave(it.id, it.path.fileName.toString().take(160), it.size, it.modifiedAt) },
                truncated, writeEnabled = allowWrites)
            respond(exchange, 200, Gson().toJson(listing).toByteArray(Charsets.UTF_8), "application/json")
        } else if (path.matches(SAVE_PATH)) {
            val source = sources.singleOrNull { it.id == path.substringAfterLast('/') }
            if (source == null) { respond(exchange, 404, "Source unavailable".toByteArray()); return }
            val real = source.path.toRealPath()
            require(real.startsWith(source.root) && !Files.isSymbolicLink(source.path))
            val before = Files.readAttributes(real, BasicFileAttributes::class.java)
            val bytes = Files.newInputStream(real, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use {
                CompanionProtocol.bounded(it, CompanionProtocol.MAX_SAVE_BYTES)
            }
            try {
                val after = Files.readAttributes(real, BasicFileAttributes::class.java)
                if (before.size() != after.size() || before.lastModifiedTime() != after.lastModifiedTime() || before.fileKey() != after.fileKey()) {
                    respond(exchange, 409, "Save changed during read".toByteArray()); return
                }
                exchange.responseHeaders.set(CompanionProtocol.RESULT_HASH_HEADER, CompanionProtocol.sha256(bytes))
                respond(exchange, 200, bytes, "application/octet-stream")
            } finally { bytes.fill(0) }
        } else respond(exchange, 404, "Unknown endpoint".toByteArray())
    }

    private fun handleWrite(exchange: HttpExchange, path: String) {
        // Always drain the bounded request body first: an early response without consuming it can
        // reset the client connection on some JDKs instead of delivering the status.
        val body = try {
            CompanionProtocol.bounded(exchange.requestBody, CompanionProtocol.MAX_SAVE_BYTES)
        } catch (_: Exception) {
            respond(exchange, 413, "Save is too large".toByteArray()); return
        }
        if (!allowWrites) { body.fill(0); respond(exchange, 403, "Companion is read-only".toByteArray()); return }
        if (!path.matches(SAVE_PATH)) { body.fill(0); respond(exchange, 404, "Unknown endpoint".toByteArray()); return }
        if (gameRunning()) { body.fill(0); respond(exchange, 423, "Close the game before syncing".toByteArray()); return }
        val expected = exchange.requestHeaders.getFirst(CompanionProtocol.WRITE_HASH_HEADER)
            ?.trim()?.lowercase().orEmpty()
        if (!expected.matches(Regex("[0-9a-f]{64}"))) {
            body.fill(0); respond(exchange, 428, "A source hash is required".toByteArray()); return
        }
        val (sources, _) = discover()
        val source = sources.singleOrNull { it.id == path.substringAfterLast('/') }
        if (source == null) { body.fill(0); respond(exchange, 404, "Source unavailable".toByteArray()); return }
        val real = source.path.toRealPath()
        require(real.startsWith(source.root) && !Files.isSymbolicLink(source.path))
        val current = Files.newInputStream(real, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use {
            CompanionProtocol.bounded(it, CompanionProtocol.MAX_SAVE_BYTES)
        }
        try {
            val currentHash = CompanionProtocol.sha256(current)
            if (currentHash != expected) { body.fill(0); respond(exchange, 409, "Save changed since it was read".toByteArray()); return }
            try {
                require(body.isNotEmpty()) { "Empty save" }
                backup(current, real)
                writeAtomically(real, body)
                invalidateDiscovery()
                val readBack = Files.readAllBytes(real)
                try {
                    require(CompanionProtocol.sha256(readBack) == CompanionProtocol.sha256(body)) {
                        "Save did not read back after write"
                    }
                    exchange.responseHeaders.set(CompanionProtocol.RESULT_HASH_HEADER, CompanionProtocol.sha256(readBack))
                    respond(exchange, 204, ByteArray(0))
                } finally { readBack.fill(0) }
            } finally { body.fill(0) }
        } finally { current.fill(0) }
    }

    private fun backup(current: ByteArray, real: Path) {
        val directory = backupDirectory ?: return
        Files.createDirectories(directory)
        val stamp = System.currentTimeMillis()
        val safeName = real.fileName.toString().replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = directory.resolve("$stamp-$safeName")
        Files.write(target, current, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
    }

    private fun writeAtomically(real: Path, bytes: ByteArray) {
        val temporary = Files.createTempFile(real.parent, ".tamerslab-sync-", ".tmp")
        try {
            FileChannel.open(temporary, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { channel ->
                var offset = 0
                while (offset < bytes.size) {
                    offset += channel.write(ByteBuffer.wrap(bytes, offset, bytes.size - offset))
                }
                channel.force(true)
            }
            try {
                Files.move(temporary, real, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, real, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            runCatching { Files.deleteIfExists(temporary) }
        }
    }

    private fun respond(exchange: HttpExchange, status: Int, bytes: ByteArray, type: String = "text/plain") {
        exchange.responseHeaders.set("Content-Type", type)
        exchange.responseHeaders.set("Cache-Control", "no-store")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private companion object {
        val SAVE_PATH = Regex("/v1/saves/[0-9a-f]{64}")
        const val DISCOVERY_TTL_MS = 750L
    }
}

/** Best-effort process guard so a running game cannot be overwritten under its own autosave. */
object GameProcessGuard {
    val DEFAULT_PROCESSES: Set<String> = setOf(
        "digimon story time stranger.exe",
        "digimon story cyber sleuth complete edition.exe",
        "digimonstorycybersleuth.exe",
        "digimonstorycybersleuthcompleteedition.exe",
    )

    fun isRunning(names: Set<String> = DEFAULT_PROCESSES): Boolean = ProcessHandle.allProcesses().anyMatch { process ->
        val command = process.info().command().orElse("").lowercase()
        val line = process.info().commandLine().orElse("").lowercase()
        names.any { name -> command.endsWith("\\$name") || command.endsWith("/$name") || line.contains(name) } ||
            (line.contains("digimon story") && (line.contains("cyber sleuth") || line.contains("time stranger")))
    }
}
