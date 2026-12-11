package com.tamerslab.transfer.data.gameSave

import com.tamerslab.domain.transfer.LinkedGameSave
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PcSaveWatcherTest {
    private val uri = "companion://connection/0123456789abcdef"
    private var now = 1_000_000L
    private var error: String? = null
    private val refreshes = mutableListOf<String>()
    private var listing: () -> List<SaveDocument> = { listOf(document(843_568, 10)) }

    private fun source(id: String = "source-1", lastSuccessAt: Long? = now - 120_000, documentUri: String = uri) =
        LinkedGameSave(sourceId = id, documentKey = "pc:$id", documentUri = documentUri,
            grantUri = "companion://connection", displayName = "0001.bin", label = "PC · 0001.bin",
            linkedAt = 0L, lastSuccessAt = lastSuccessAt)

    private fun document(size: Long, modifiedAt: Long) =
        SaveDocument(key = "pc:$uri", uri = uri, grantUri = "companion://connection", name = "0001.bin",
            size = size, modifiedAt = modifiedAt, origin = "PC")

    private fun watcher(vararg sources: LinkedGameSave): PcSaveWatcher {
        val linked = sources.toList()
        return PcSaveWatcher(
            linkedPcSources = { linked },
            connectionOf = { value -> if (value.startsWith("companion://")) "connection" else null },
            listSaves = { listing() },
            refresh = { id -> refreshes += id },
            lastError = { error },
            clock = { now },
        )
    }

    @Test fun refreshesOnlyWhenThePcSaveFingerprintChanges() = runTest {
        val watcher = watcher(source())
        watcher.poll() // first sight with a stale cached read
        watcher.poll() // unchanged
        assertEquals(listOf("source-1"), refreshes)
        listing = { listOf(document(843_568, 11)) }
        watcher.poll()
        assertEquals(listOf("source-1", "source-1"), refreshes)
    }

    @Test fun aRecentlyReadSourceIsNotReadAgainOnFirstSight() = runTest {
        val watcher = watcher(source(lastSuccessAt = now - 1_000))
        watcher.poll()
        assertEquals(emptyList<String>(), refreshes)
        // The baseline is now recorded, so a later change still refreshes.
        listing = { listOf(document(843_568, 11)) }
        watcher.poll()
        assertEquals(listOf("source-1"), refreshes)
    }

    @Test fun aFailedRefreshIsRetriedOnTheNextTick() = runTest {
        error = "UNAVAILABLE"
        val watcher = watcher(source())
        watcher.poll()
        watcher.poll()
        assertEquals(listOf("source-1", "source-1"), refreshes)
        error = null
        watcher.poll()
        watcher.poll()
        assertEquals(listOf("source-1", "source-1", "source-1"), refreshes)
    }

    @Test fun localSourcesAndMissingRemoteEntriesAreIgnored() = runTest {
        val watcher = watcher(source(id = "local", documentUri = "content://save/1"))
        listing = { emptyList() }
        watcher.poll()
        assertEquals(emptyList<String>(), refreshes)
    }
}
