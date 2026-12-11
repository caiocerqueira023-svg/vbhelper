package com.tamerslab.transfer.data.gameSave

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

interface SaveDocumentWrite {
    fun canWrite(documentUri: String, grantUri: String): Boolean

    /**
     * True when [write] itself rejects a stale source (the PC companion's SHA-256 precondition), so
     * the send/move path can skip a second full remote read immediately before the write.
     */
    fun verifiesRevisionOnWrite(documentUri: String): Boolean = false

    /**
     * @param expectedRevision the exact source revision the candidate was built from. Local SAF
     * writers keep the existing file-based preflight; the PC companion sends it as an If-Match hash
     * so a PC save changed meanwhile is never overwritten.
     * @return the SHA-256 the provider read back after the write when it can prove the exact bytes
     * that landed, or null when only a caller-side reread can verify it (local SAF).
     */
    suspend fun write(documentUri: String, bytes: ByteArray, expectedRevision: String? = null): String?
}

/** Local SAF writer. The coordinator must durably back up and preflight before calling write. */
class AndroidSaveDocumentWrite(context: Context) : SaveDocumentWrite {
    private val resolver = context.applicationContext.contentResolver
    override fun canWrite(documentUri: String, grantUri: String): Boolean {
        val document = Uri.parse(documentUri)
        if (document.scheme != "content") return false
        val grant = Uri.parse(grantUri)
        // A picked document and a discovered document under a granted tree both authorize writes.
        return resolver.persistedUriPermissions.any {
            (it.uri == document || it.uri == grant) && it.isReadPermission && it.isWritePermission
        }
    }

    override suspend fun write(documentUri: String, bytes: ByteArray, expectedRevision: String?): String? = withContext(Dispatchers.IO) {
        // Every registered native format writes its own exact candidate size: 64 KiB NDS images,
        // 843 KiB Cyber Sleuth PC/Switch files and ~3 MB Time Stranger containers. Never assume the
        // World DS size here; the journal already bound the exact candidate revision to these bytes.
        require(bytes.isNotEmpty() && bytes.size <= MAX_NATIVE_BYTES) { "Unsupported native save size" }
        require(Uri.parse(documentUri).scheme == "content")
        requireNotNull(resolver.openOutputStream(Uri.parse(documentUri), "rwt")) { "Writable document unavailable" }.use { output ->
            var offset = 0
            while (offset < bytes.size) {
                coroutineContext.ensureActive()
                val count = minOf(8192, bytes.size - offset)
                output.write(bytes, offset, count)
                offset += count
            }
            output.flush()
        }
        null
    }

    private companion object {
        /** Same upper bound as the native container archive; bounded so a bad candidate cannot stream forever. */
        const val MAX_NATIVE_BYTES = 64 * 1024 * 1024
    }
}

/** Routes local SAF documents to the Android writer and PC companion documents to the pinned TLS peer. */
class LinkedSaveDocumentWrite(private val local: AndroidSaveDocumentWrite,
    private val companion: LocalCompanionClient) : SaveDocumentWrite {
    override fun canWrite(documentUri: String, grantUri: String): Boolean =
        if (documentUri.startsWith("companion://")) companion.canWrite(documentUri, grantUri)
        else local.canWrite(documentUri, grantUri)

    override fun verifiesRevisionOnWrite(documentUri: String): Boolean =
        documentUri.startsWith("companion://")

    override suspend fun write(documentUri: String, bytes: ByteArray, expectedRevision: String?): String? =
        if (documentUri.startsWith("companion://")) companion.write(documentUri, bytes, expectedRevision)
        else local.write(documentUri, bytes, expectedRevision)
}
