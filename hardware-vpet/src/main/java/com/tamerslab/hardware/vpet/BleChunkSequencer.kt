package com.tamerslab.hardware.vpet

import java.util.ArrayDeque

/** Outcome of one BLE characteristic write, as reported back by the platform. */
enum class WriteOutcome {
    /** The stack accepted and delivered the write. */
    SUCCESS,

    /** The stack rejected the write or reported an error; the chunk must be retried. */
    FAILURE,
}

/**
 * Pure write sequencer shared by BLE adapters (no Android types, so it runs in JVM tests).
 *
 * BLE adapters such as the BTCom accept one characteristic write at a time, so [enqueue] splits
 * the text into [chunkSize]-byte chunks and hands them to the platform one by one through
 * [Listener.onWrite]. A chunk is only retired after [onWriteCompleted] reports
 * [WriteOutcome.SUCCESS]: a timeout ([onTimeout]) or an explicit failure re-queues the *same*
 * chunk at the head of the queue instead of pretending it was delivered (the old adapter did the
 * latter, which desynchronised the V-Pet protocol).
 *
 * Every dispatch gets a monotonically increasing generation. Receivers must store the generation
 * they receive and pass it back to [onWriteCompleted], so a completion that arrives after a retry
 * or after [onDisconnected] is ignored instead of advancing the queue. After [MAX_ATTEMPTS]
 * attempts the sequencer reports exactly one [Listener.onFailure] and clears its queue; any later
 * enqueue is ignored until [reset]. [onDisconnected] invalidates pending callbacks without
 * reporting a failure because the adapter reports the connection change itself.
 *
 * Not thread-safe: call it from a single thread (the main thread in [BtComLink]).
 *
 * @param chunkSize maximum payload of one characteristic write, in bytes.
 * @param listener receiver that performs the writes and reports a definitive transport failure.
 */
class BleChunkSequencer(
    private val chunkSize: Int,
    private val listener: Listener,
) {

    /** Receives writes to hand to the platform and the definitive transport failure. */
    interface Listener {
        /** Sends one chunk; [generation] must be stored and passed back on completion. */
        fun onWrite(chunk: ByteArray, generation: Int)

        /** Called once when the write retries are exhausted; the link must be torn down. */
        fun onFailure(message: String)
    }

    private val queue = ArrayDeque<ByteArray>()
    private var inFlight: ByteArray? = null
    private var attempts = 0
    private var generation = 0
    private var failed = false
    private var disconnected = false

    /** Generation of the current dispatch; a stale callback carries a different value. */
    val currentGeneration: Int
        get() = generation

    init {
        require(chunkSize > 0) { "chunkSize must be positive, was $chunkSize" }
    }

    /**
     * Appends [bytes] to the queue, splitting it into [chunkSize]-byte chunks, and starts the
     * first pending write when the link is idle. Empty arrays and closed sequencers are no-ops.
     */
    fun enqueue(bytes: ByteArray) {
        if (failed || disconnected || bytes.isEmpty()) return
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + chunkSize, bytes.size)
            queue.addLast(bytes.copyOfRange(offset, end))
            offset = end
        }
        dispatchNext()
    }

    /** Completion for the current dispatch, for adapters that cannot report a generation. */
    fun onWriteCompleted(status: WriteOutcome) {
        onWriteCompleted(status, currentGeneration)
    }

    /**
     * Completion of one platform write. [generation] must be the value received in
     * [Listener.onWrite]; completions from an older generation are ignored.
     */
    fun onWriteCompleted(status: WriteOutcome, generation: Int) {
        if (failed || disconnected) return
        val chunk = inFlight ?: return
        if (generation != this.generation) return
        when (status) {
            WriteOutcome.SUCCESS -> {
                inFlight = null
                attempts = 0
                dispatchNext()
            }
            WriteOutcome.FAILURE -> retryOrFail(chunk)
        }
    }

    /** The platform watchdog expired: retry the same chunk instead of assuming delivery. */
    fun onTimeout() {
        if (failed || disconnected) return
        val chunk = inFlight ?: return
        retryOrFail(chunk)
    }

    /** Invalidates pending callbacks and drops everything still queued (link lost). */
    fun onDisconnected() {
        disconnected = true
        inFlight = null
        attempts = 0
        generation++
        queue.clear()
    }

    /** Re-arms the sequencer for a new connection after [onDisconnected] or a failure. */
    fun reset() {
        failed = false
        disconnected = false
        inFlight = null
        attempts = 0
        generation++
        queue.clear()
    }

    private fun retryOrFail(chunk: ByteArray) {
        inFlight = null
        attempts++
        generation++
        if (attempts >= MAX_ATTEMPTS) {
            fail()
            return
        }
        queue.addFirst(chunk)
        dispatchNext()
    }

    private fun dispatchNext() {
        if (failed || disconnected || inFlight != null) return
        val chunk = queue.pollFirst() ?: return
        inFlight = chunk
        generation++
        listener.onWrite(chunk, generation)
    }

    private fun fail() {
        failed = true
        inFlight = null
        attempts = 0
        generation++
        queue.clear()
        listener.onFailure(FAILURE_MESSAGE)
    }

    companion object {
        /** Maximum number of tries for one chunk before the transport is declared broken. */
        const val MAX_ATTEMPTS = 3

        /** User-facing message for the single transport failure callback. */
        const val FAILURE_MESSAGE = "The BTCom stopped answering; reconnect and try again."
    }
}
