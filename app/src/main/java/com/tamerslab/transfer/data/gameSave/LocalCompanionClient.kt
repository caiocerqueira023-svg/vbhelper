package com.tamerslab.transfer.data.gameSave

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.tamerslab.companionprotocol.*
import com.tamerslab.data.database.AppDatabase
import com.tamerslab.domain.transfer.CompanionConnection
import com.tamerslab.gamesave.SaveObservation
import com.tamerslab.gamesave.SaveReaderRegistry
import com.tamerslab.gamesave.CapturedSave
import kotlinx.coroutines.*
import java.io.IOException
import java.security.KeyStore
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection

/** Android Keystore protects pairing tokens; the database stores only authenticated ciphertext. */
class CompanionTokenCipher {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("vbhelper_pc_pairing_v1", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("vbhelper_pc_pairing_v1", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    @Synchronized fun encrypt(id: String, secret: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()); updateAAD(id.toByteArray()) }
        return Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(secret.toByteArray(Charsets.UTF_8)))
    }
    @Synchronized fun decrypt(id: String, value: String): String {
        try {
            val bytes = Base64.getDecoder().decode(value)
            require(bytes.size in 29..1024)
            return Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
                updateAAD(id.toByteArray())
                doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
            }
        } catch (_: Exception) { throw SecurityException("Pair this companion again") }
    }
}

/** A PC companion rejected a write with an HTTP status the app can explain. */
class CompanionSyncException(val status: Int, message: String) : IOException(message)

class LocalCompanionClient(private val db: AppDatabase, private val tokens: CompanionTokenCipher = CompanionTokenCipher()) : SaveDocumentAccess, SaveDocumentWrite {
    private val dao get() = db.transferContinuityDao()

    suspend fun pair(link: String, label: String): CompanionConnection = withContext(Dispatchers.IO) {
        val pairing = CompanionPairing.parse(link)
        val clean = label.trim()
        require(clean.isNotEmpty() && clean.length <= 160 && clean.none(Char::isISOControl))
        listing(pairing) // Pair only after validating the actual pinned/authenticated peer.
        val previous = dao.byServer(pairing.serverId)
        val id = previous?.connectionId ?: UUID.randomUUID().toString()
        CompanionConnection(id, pairing.serverId, clean, pairing.host, pairing.port, pairing.pin,
            tokens.encrypt(id, pairing.token), System.currentTimeMillis()).also { dao.saveConnection(it) }
    }

    private fun pairing(connection: CompanionConnection) = CompanionPairing(connection.serverId, connection.host,
        connection.port, connection.certificatePin, tokens.decrypt(connection.connectionId, connection.encryptedToken))

    private suspend fun listing(pairing: CompanionPairing): CompanionListing = request(pairing, "/v1/sources") { connection ->
        connection.inputStream.use { CompanionProtocol.listing(CompanionProtocol.bounded(it, CompanionProtocol.MAX_LISTING_BYTES), pairing) }
    }

    suspend fun connections() = dao.connections()

    /**
     * A LAN probe, not a save read: it must survive the first TLS handshake after the phone wakes
     * or the companion briefly waits on a disk walk. Four seconds was short enough to report a
     * perfectly reachable PC as offline.
     */
    suspend fun isReachable(connectionId: String): Boolean = withContext(Dispatchers.IO) {
        withTimeoutOrNull(8_000) {
            val connection = dao.connection(connectionId) ?: return@withTimeoutOrNull false
            runCatching { listing(pairing(connection)) }.isSuccess
        } ?: false
    }

    /** Probes every previously paired companion at once so one stale pairing cannot hide a live one. */
    suspend fun anyReachable(connectionIds: Collection<String>): Boolean = withContext(Dispatchers.IO) {
        coroutineScope { connectionIds.distinct().map { id -> async { isReachable(id) } }.awaitAll().any { it } }
    }

    /** `companion://<connectionId>/<remoteSourceId>` -> connectionId. */
    fun connectionId(documentUri: String): String? = runCatching {
        Uri.parse(documentUri).takeIf { it.scheme == "companion" }?.host
    }.getOrNull()

    suspend fun discover(id: String): SaveFolderResult = withContext(Dispatchers.IO) {
        val connection = dao.connection(id) ?: throw SecurityException("Companion was forgotten")
        val found = listing(pairing(connection))
        SaveFolderResult(found.saves.map { source -> SaveDocument("pc:${connection.serverId}:${source.id}",
            "companion://$id/${source.id}", "companion://$id", source.name,
            size = source.bytes, modifiedAt = source.modifiedAt, origin = "PC") }, found.truncated)
    }

    override suspend fun read(uri: String, registry: SaveReaderRegistry): SaveObservation = withContext(Dispatchers.IO) {
        capture(uri, registry).use { it.observation }
    }

    override suspend fun capture(uri: String, registry: SaveReaderRegistry): CapturedSave = withContext(Dispatchers.IO) {
        val locator = Uri.parse(uri)
        require(locator.scheme == "companion" && locator.pathSegments.size == 1 && CompanionProtocol.SOURCE_ID.matches(locator.pathSegments.single()))
        val connection = dao.connection(requireNotNull(locator.host)) ?: throw SecurityException("Companion was forgotten")
        val result = request(pairing(connection), "/v1/saves/${locator.pathSegments.single()}") { remote -> remote.inputStream.use(registry::capture) }
        if (dao.connection(connection.connectionId)?.encryptedToken != connection.encryptedToken) {
            result.close(); throw SecurityException("Companion pairing changed during read")
        }
        result
    }

    override fun canWrite(documentUri: String, grantUri: String): Boolean =
        documentUri.startsWith("companion://")

    override suspend fun write(documentUri: String, bytes: ByteArray, expectedRevision: String?): String? = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty() && bytes.size <= CompanionProtocol.MAX_SAVE_BYTES) { "Unsupported native save size" }
        val expected = expectedRevision?.lowercase()
        require(expected != null && expected.matches(Regex("[0-9a-f]{64}"))) { "The source hash is required for a PC write" }
        val locator = Uri.parse(documentUri)
        require(locator.scheme == "companion" && locator.pathSegments.size == 1 &&
            CompanionProtocol.SOURCE_ID.matches(locator.pathSegments.single()))
        val connection = dao.connection(requireNotNull(locator.host)) ?: throw SecurityException("Companion was forgotten")
        val remote = CompanionProtocol.connection(pairing(connection), "/v1/saves/${locator.pathSegments.single()}").apply {
            requestMethod = "PUT"
            doOutput = true
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty(CompanionProtocol.WRITE_HASH_HEADER, expected)
            setFixedLengthStreamingMode(bytes.size)
        }
        try {
            remote.outputStream.use { it.write(bytes) }
            when (val status = remote.responseCode) {
                200, 204 -> remote.getHeaderField(CompanionProtocol.RESULT_HASH_HEADER)
                    ?.trim()?.lowercase()?.takeIf { it.matches(HEX_SHA256) }
                403 -> throw CompanionSyncException(status, "This PC companion is read-only")
                409 -> throw CompanionSyncException(status, "The PC save changed since it was read; refresh and retry")
                423 -> throw CompanionSyncException(status, "Close the game on the PC before syncing")
                428 -> throw CompanionSyncException(status, "The PC companion requires a source hash")
                else -> throw CompanionSyncException(status, "The PC companion rejected the save")
            }
        } finally { remote.disconnect() }
    }

    private suspend fun <T> request(pairing: CompanionPairing, path: String, consume: (HttpsURLConnection) -> T): T = withTimeout(30_000) {
        withContext(Dispatchers.IO) { coroutineScope {
            val connection = CompanionProtocol.connection(pairing, path)
            var completed = false
            val watcher = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() } finally { if (!completed) connection.disconnect() }
            }
            try {
                when (connection.responseCode) {
                    // Success leaves the socket in the JVM keep-alive pool: the next request of the
                    // same transfer reuses TLS instead of paying another handshake.
                    200 -> consume(connection).also { completed = true }
                    401, 403 -> throw SecurityException("Companion pairing or local access required")
                    else -> throw IOException("Companion source unavailable")
                }
            } finally {
                if (!completed) connection.disconnect()
                watcher.cancelAndJoin()
            }
        } }
    }

    private companion object { val HEX_SHA256 = Regex("[0-9a-f]{64}") }
}

class LinkedSaveDocuments(private val local: AndroidSaveDocuments, private val pc: LocalCompanionClient) : SaveDocumentAccess {
    override suspend fun read(uri: String, registry: SaveReaderRegistry): SaveObservation =
        if (uri.startsWith("companion://")) pc.read(uri, registry) else local.read(uri, registry)
    override suspend fun capture(uri: String, registry: SaveReaderRegistry): CapturedSave =
        if (uri.startsWith("companion://")) pc.capture(uri, registry) else local.capture(uri, registry)
}
