package com.tamerslab.hardware.vpet

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the pure BLE chunk state machine: ordering, completion gating, timeout retries,
 * stale-callback invalidation and transport failure. No Android classes are involved.
 */
class BleChunkSequencerTest {

    /** Captures the writes the sequencer hands to the platform. */
    private class Recorder : BleChunkSequencer.Listener {
        val chunks = ArrayList<ByteArray>()
        val generations = ArrayList<Int>()
        val failures = ArrayList<String>()

        override fun onWrite(chunk: ByteArray, generation: Int) {
            chunks.add(chunk.copyOf())
            generations.add(generation)
        }

        override fun onFailure(message: String) {
            failures.add(message)
        }

        fun lastGeneration(): Int = generations.last()
    }

    private fun sequencer(recorder: Recorder, chunkSize: Int = 20): BleChunkSequencer =
        BleChunkSequencer(chunkSize = chunkSize, listener = recorder)

    private fun payload(size: Int): ByteArray = ByteArray(size) { index -> (index + 1).toByte() }

    private fun completeCurrent(sequencer: BleChunkSequencer, recorder: Recorder) {
        sequencer.onWriteCompleted(WriteOutcome.SUCCESS, recorder.lastGeneration())
    }

    @Test
    fun fragmentsIntoTwentyByteChunksInOrderAndOnlyAdvancesAfterSuccess() {
        val recorder = Recorder()
        val sequencer = sequencer(recorder)
        val bytes = payload(45)

        sequencer.enqueue(bytes)
        assertEquals(1, recorder.chunks.size)
        assertArrayEquals(bytes.copyOfRange(0, 20), recorder.chunks[0])

        completeCurrent(sequencer, recorder)
        assertEquals(2, recorder.chunks.size)
        assertArrayEquals(bytes.copyOfRange(20, 40), recorder.chunks[1])

        completeCurrent(sequencer, recorder)
        assertEquals(3, recorder.chunks.size)
        assertArrayEquals(bytes.copyOfRange(40, 45), recorder.chunks[2])
        assertEquals(bytes.size, recorder.chunks.sumOf { chunk -> chunk.size })

        completeCurrent(sequencer, recorder)
        assertEquals("the queue must stay empty after the last chunk", 3, recorder.chunks.size)
        assertTrue(recorder.failures.isEmpty())
    }

    @Test
    fun queuedPayloadsKeepFifoOrder() {
        val recorder = Recorder()
        val sequencer = sequencer(recorder)

        sequencer.enqueue(byteArrayOf(1, 2))
        sequencer.enqueue(byteArrayOf(3, 4))
        assertEquals(1, recorder.chunks.size)
        assertArrayEquals(byteArrayOf(1, 2), recorder.chunks[0])

        completeCurrent(sequencer, recorder)
        assertEquals(2, recorder.chunks.size)
        assertArrayEquals(byteArrayOf(3, 4), recorder.chunks[1])
        assertTrue(recorder.failures.isEmpty())
    }

    @Test
    fun timeoutRetriesTheSameChunkAndIgnoresTheLateCallback() {
        val recorder = Recorder()
        val sequencer = sequencer(recorder)
        sequencer.enqueue(payload(45))
        val firstChunk = recorder.chunks[0].copyOf()
        val firstGeneration = recorder.generations[0]

        sequencer.onTimeout()
        assertEquals(2, recorder.chunks.size)
        assertTrue(recorder.failures.isEmpty())
        assertArrayEquals(firstChunk, recorder.chunks[1])
        assertTrue("retry must use a fresh generation", recorder.generations[1] != firstGeneration)

        // The stack finally reports the timed-out write: it must not advance the queue.
        sequencer.onWriteCompleted(WriteOutcome.SUCCESS, firstGeneration)
        assertEquals(2, recorder.chunks.size)

        completeCurrent(sequencer, recorder)
        assertEquals(3, recorder.chunks.size)
        assertArrayEquals(payload(45).copyOfRange(20, 40), recorder.chunks[2])
        assertTrue(recorder.failures.isEmpty())
    }

    @Test
    fun failedWriteIsRetriedInsteadOfBeingTreatedAsDelivered() {
        val recorder = Recorder()
        val sequencer = sequencer(recorder)
        sequencer.enqueue(payload(21))

        sequencer.onWriteCompleted(WriteOutcome.FAILURE, recorder.lastGeneration())
        assertEquals(2, recorder.chunks.size)
        assertArrayEquals(recorder.chunks[0], recorder.chunks[1])

        sequencer.onWriteCompleted(WriteOutcome.FAILURE, recorder.lastGeneration())
        sequencer.onWriteCompleted(WriteOutcome.FAILURE, recorder.lastGeneration())
        assertEquals(BleChunkSequencer.MAX_ATTEMPTS, recorder.chunks.size)
        assertEquals(1, recorder.failures.size)
        assertEquals(BleChunkSequencer.FAILURE_MESSAGE, recorder.failures.single())
    }

    @Test
    fun threeTimeoutsReportOneFailureAndClearTheQueue() {
        val recorder = Recorder()
        val sequencer = sequencer(recorder)
        sequencer.enqueue(payload(45))

        repeat(BleChunkSequencer.MAX_ATTEMPTS) { sequencer.onTimeout() }

        assertEquals(BleChunkSequencer.MAX_ATTEMPTS, recorder.chunks.size)
        assertEquals(1, recorder.failures.size)
        assertEquals(BleChunkSequencer.FAILURE_MESSAGE, recorder.failures.single())

        val writesAfterFailure = recorder.chunks.size
        sequencer.onTimeout()
        sequencer.onWriteCompleted(WriteOutcome.SUCCESS, recorder.lastGeneration())
        sequencer.enqueue(byteArrayOf(9, 9))
        assertEquals("the failed sequencer must not emit more writes", writesAfterFailure, recorder.chunks.size)
        assertEquals(1, recorder.failures.size)
    }

    @Test
    fun enqueueAfterDisconnectEmitsNoWrites() {
        val recorder = Recorder()
        val sequencer = sequencer(recorder)
        sequencer.enqueue(byteArrayOf(1))

        sequencer.onDisconnected()
        sequencer.enqueue(byteArrayOf(2))
        sequencer.onTimeout()

        assertEquals(1, recorder.chunks.size)
        assertTrue(recorder.failures.isEmpty())
    }

    @Test
    fun disconnectInvalidatesPendingCallbacksAndResetReArmsTheSequencer() {
        val recorder = Recorder()
        val sequencer = sequencer(recorder)
        sequencer.enqueue(byteArrayOf(1))
        val pendingGeneration = recorder.generations[0]

        sequencer.onDisconnected()
        sequencer.onWriteCompleted(WriteOutcome.SUCCESS, pendingGeneration)
        assertEquals("a callback from before the disconnect must be ignored", 1, recorder.chunks.size)

        sequencer.reset()
        sequencer.enqueue(byteArrayOf(7))
        assertEquals(2, recorder.chunks.size)
        assertArrayEquals(byteArrayOf(7), recorder.chunks[1])
        assertTrue(recorder.failures.isEmpty())
    }

    @Test
    fun timeoutWithoutPendingWriteIsIgnored() {
        val recorder = Recorder()
        val sequencer = sequencer(recorder)

        sequencer.onTimeout()
        sequencer.enqueue(ByteArray(0))

        assertTrue(recorder.chunks.isEmpty())
        assertTrue(recorder.failures.isEmpty())
    }

    @Test
    fun duplicateCompletionAfterSuccessIsIgnored() {
        val recorder = Recorder()
        val sequencer = sequencer(recorder)
        sequencer.enqueue(payload(21))

        val firstGeneration = recorder.generations[0]
        sequencer.onWriteCompleted(WriteOutcome.SUCCESS, firstGeneration)
        assertEquals(2, recorder.chunks.size)

        sequencer.onWriteCompleted(WriteOutcome.SUCCESS, firstGeneration)
        assertEquals(2, recorder.chunks.size)
        assertTrue(recorder.failures.isEmpty())
    }
}
