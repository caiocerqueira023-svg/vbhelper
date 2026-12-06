package com.tamerslab.pccompanion

import com.tamerslab.companionprotocol.*
import com.tamerslab.gamesave.TimeStrangerSaveReader
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class CompanionWriteTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun saveRoot(): Pair<java.nio.file.Path, java.nio.file.Path> {
        val root = temporary.newFolder("saves").toPath()
        val file = root.resolve("0001.bin")
        Files.write(file, ByteArray(TimeStrangerSaveReader.FILE_BYTES) { (it % 251).toByte() })
        return root to file
    }

    private fun pair(identity: CompanionIdentity, port: Int) =
        CompanionPairing(identity.serverId, "127.0.0.1", port, identity.pin, identity.token)

    private fun listing(pairing: CompanionPairing): CompanionListing =
        CompanionProtocol.connection(pairing, "/v1/sources").let { connection ->
            try {
                CompanionProtocol.listing(connection.inputStream.use {
                    CompanionProtocol.bounded(it, CompanionProtocol.MAX_LISTING_BYTES)
                }, pairing)
            } finally { connection.disconnect() }
        }

    private fun put(pairing: CompanionPairing, id: String, bytes: ByteArray, expected: String): Int =
        CompanionProtocol.connection(pairing, "/v1/saves/$id").let { connection ->
            connection.requestMethod = "PUT"
            connection.doOutput = true
            connection.setRequestProperty(CompanionProtocol.WRITE_HASH_HEADER, expected)
            connection.setFixedLengthStreamingMode(bytes.size)
            try {
                connection.outputStream.use { it.write(bytes) }
                connection.responseCode
            } finally { connection.disconnect() }
        }

    @Test fun writeEnabledCompanionReplacesTheSaveWithABackup() {
        val identity = CompanionIdentity.load(temporary.newFolder("identity").toPath())
        val (root, file) = saveRoot()
        val backup = temporary.newFolder("backups").toPath()
        val original = Files.readAllBytes(file)
        ReadOnlyCompanionServer(identity, listOf(root), 0, "127.0.0.1", allowWrites = true,
            backupDirectory = backup, gameRunning = { false }).use { server ->
            server.start()
            val pairing = pair(identity, server.port)
            val listing = listing(pairing)
            assertTrue(listing.writeEnabled)
            val source = listing.saves.single()
            val replacement = ByteArray(original.size) { 7 }
            assertEquals(409, put(pairing, source.id, replacement, "0".repeat(64)))
            assertArrayEquals(original, Files.readAllBytes(file))
            assertEquals(204, put(pairing, source.id, replacement,
                CompanionProtocol.sha256(original)))
            assertArrayEquals(replacement, Files.readAllBytes(file))
            assertEquals(1, Files.list(backup).use { it.count() })
            assertArrayEquals(original, Files.readAllBytes(Files.list(backup).use { it.toList().single() }))
        }
    }

    @Test fun aRunningGameBlocksWrites() {
        val identity = CompanionIdentity.load(temporary.newFolder("identity").toPath())
        val (root, file) = saveRoot()
        val original = Files.readAllBytes(file)
        ReadOnlyCompanionServer(identity, listOf(root), 0, "127.0.0.1", allowWrites = true,
            backupDirectory = temporary.newFolder("backups").toPath(), gameRunning = { true }).use { server ->
            server.start()
            val pairing = pair(identity, server.port)
            val source = listing(pairing).saves.single()
            assertEquals(423, put(pairing, source.id, ByteArray(original.size) { 3 },
                CompanionProtocol.sha256(original)))
            assertArrayEquals(original, Files.readAllBytes(file))
        }
    }

    @Test fun readOnlyCompanionRejectsWrites() {
        val identity = CompanionIdentity.load(temporary.newFolder("identity").toPath())
        val (root, file) = saveRoot()
        val original = Files.readAllBytes(file)
        ReadOnlyCompanionServer(identity, listOf(root), 0, "127.0.0.1").use { server ->
            server.start()
            val pairing = pair(identity, server.port)
            assertFalse(listing(pairing).writeEnabled)
            val source = listing(pairing).saves.single()
            assertEquals(403, put(pairing, source.id, ByteArray(original.size) { 3 },
                CompanionProtocol.sha256(original)))
            assertArrayEquals(original, Files.readAllBytes(file))
        }
    }

    @Test fun locatorFindsTheStandardCyberSleuthFolderAndAGamedataSaveFolder() {
        val home = temporary.newFolder("home").toPath()
        val local = temporary.newFolder("local").toPath()
        val cs = local.resolve("BANDAI NAMCO Entertainment/Digimon Story Cyber Sleuth Complete Edition/Saved/SaveGames")
        Files.createDirectories(cs)
        val ts = home.resolve("Games/Digimon Story Time Stranger/gamedata/savedata")
        Files.createDirectories(ts)
        val found = CompanionSaveLocator.detect(home = home, localAppData = local, roots = emptyList())
        assertTrue(found.any { it.fileName.toString() == "SaveGames" })
        assertTrue(found.any { it.fileName.toString() == "savedata" })
    }
}
