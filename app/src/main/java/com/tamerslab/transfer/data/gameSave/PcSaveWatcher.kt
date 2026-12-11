package com.tamerslab.transfer.data.gameSave

import com.tamerslab.domain.transfer.LinkedGameSave
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps a linked PC save in step with the file on the PC.
 *
 * The companion is the live document, so a save written by the game must reach the app without the
 * player remembering to press refresh. Polling the cheap listing (name/size/mtime) and reading the
 * save only when its fingerprint changes keeps the cost to one small request per interval instead of
 * re-downloading every save. A source seen for the first time in this process is read once unless a
 * read finished a moment ago, which also aligns the cache after the app was closed.
 */
class PcSaveWatcher(
    private val linkedPcSources: suspend () -> List<LinkedGameSave>,
    private val connectionOf: (String) -> String?,
    private val listSaves: suspend (String) -> List<SaveDocument>,
    private val refresh: suspend (String) -> Unit,
    private val lastError: suspend (String) -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val firstReadFreshnessMs: Long = 60_000,
    private val intervalMs: Long = 15_000,
) {
    private data class Fingerprint(val bytes: Long, val modifiedAt: Long)
    private val seen = mutableMapOf<String, Fingerprint>()

    suspend fun run() {
        while (currentCoroutineContext().isActive) {
            try { poll() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* A transient listing failure must not stop the watcher. */ }
            delay(intervalMs)
        }
    }

    suspend fun poll() = withContext(Dispatchers.IO) {
        val sources = linkedPcSources().filter { it.documentUri.startsWith("companion://") }
        if (sources.isEmpty()) { seen.clear(); return@withContext }
        seen.keys.retainAll(sources.map { it.sourceId }.toSet())
        for ((connectionId, linked) in sources.groupBy { connectionOf(it.documentUri) }) {
            if (connectionId == null) continue
            // A powered-off PC must not stall the loop on an ARP/TCP timeout. `withTimeoutOrNull`
            // returns null for its own timeout; a real cancellation still propagates.
            val remote = try {
                withTimeoutOrNull(8_000) { listSaves(connectionId) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } ?: continue
            val byUri = remote.associateBy { it.uri }
            for (source in linked) {
                val document = byUri[source.documentUri] ?: continue
                val fingerprint = Fingerprint(document.size, document.modifiedAt)
                val previous = seen[source.sourceId]
                val changed = previous != null && previous != fingerprint
                val firstSeen = previous == null &&
                    clock() - (source.lastSuccessAt ?: 0L) > firstReadFreshnessMs
                if (changed || firstSeen) {
                    refresh(source.sourceId)
                    // A failed read keeps the old baseline so the next tick retries instead of
                    // silently accepting a stale cached save.
                    if (lastError(source.sourceId) != null) continue
                }
                seen[source.sourceId] = fingerprint
            }
        }
    }
}
