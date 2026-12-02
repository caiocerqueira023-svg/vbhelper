package com.tamerslab.hardware.vpet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Integrity barrier of the 16-bit read flow (P0): a partial or checksum-invalid payload must
 * never finish the read, never reach the caller and never teach the device version.
 *
 * The decoder API keeps returning partial payloads (pinned by `VpetDecodersTest`); these tests
 * pin that [VpetReadSession] rejects them before finishing, retries the request and, after
 * [VpetReadSession.MAX_ATTEMPTS], fails exactly once with [VpetReadFailure.InvalidData].
 */
class VpetIntegrityTest {

    private class Harness(model: VpetModel, initialVersion: Int) {
        val scheduler = FakeVpetScheduler()
        val sent = ArrayList<String>()
        val listener = RecordingVpetListener()
        val session: VpetReadSession = VpetReadSession(
            model = model,
            initialVersion = initialVersion,
            send = { command -> sent.add(command) },
            scheduler = scheduler,
            listener = listener,
        ).also { session -> session.timeSource = { scheduler.nowMillis } }
    }

    /** Delivers [lines] until a result or failure stops the read. */
    private fun deliver(harness: Harness, lines: List<String>) {
        for (line in lines) {
            if (harness.listener.results.isNotEmpty() || harness.listener.failures.isNotEmpty()) return
            harness.session.receiveLine(line)
        }
    }

    private fun sentCommands(harness: Harness): List<String> =
        harness.sent.filter { it != VpetDigiRom.STOP_COMMAND }

    /**
     * Corrupts the high nibble of the 10th `r:XXXX` word, which carries the DM20 checksum digit,
     * leaving every field the decoder reads intact.
     */
    private fun corruptDm20Checksum(lines: List<String>): List<String> =
        lines.mapIndexed { index, line ->
            if (index != lines.lastIndex) {
                line
            } else {
                "r:" + VpetProtocol.hex4(line.removePrefix("r:").toInt(16) xor 0x1000)
            }
        }

    @Test
    fun dm20PartialReadIsRejectedAndRequestedAgain() {
        val harness = Harness(VpetModel.DM20, 0)
        val responder = VpetSimulator.responsesFor(VpetModel.DM20, 3, 4)
        harness.session.start()
        assertEquals(1, sentCommands(harness).size)

        // Only 4 of the 10 packets arrive; the decoder still produces an incomplete payload.
        deliver(harness, responder(harness.sent.last()).take(4))
        harness.scheduler.advanceBy(VpetReadSession.PACKET_TIMEOUT_MS)

        assertTrue("a partial read must not finish", harness.listener.results.isEmpty())
        assertTrue(harness.listener.failures.isEmpty())
        assertEquals("the session must request the read again", 2, sentCommands(harness).size)
        assertEquals(VpetDigiRom.commandFor(VpetModel.DM20, 0), harness.sent.last())
        assertEquals("a partial payload must not teach the version", 0, harness.session.learnedVersion())
        assertTrue(harness.listener.statuses.any { it.contains("incomplete or invalid") })
    }

    @Test
    fun dm20CorruptedChecksumIsRejectedAndVersionIsNotLearned() {
        val harness = Harness(VpetModel.DM20, 0)
        val responder = VpetSimulator.responsesFor(VpetModel.DM20, 3, 4)
        harness.session.start()

        deliver(harness, corruptDm20Checksum(responder(harness.sent.last())))

        assertTrue("an invalid checksum must not finish", harness.listener.results.isEmpty())
        assertTrue(harness.listener.failures.isEmpty())
        assertEquals("the session must request the read again", 2, sentCommands(harness).size)
        assertEquals(VpetDigiRom.commandFor(VpetModel.DM20, 0), harness.sent.last())
        assertEquals("the version must not be learned from invalid data", 0, harness.session.learnedVersion())
        assertTrue(harness.listener.statuses.any { it.contains("incomplete or invalid") })
        assertFalse(
            "version learning (5 %) must not run for an invalid payload",
            harness.listener.progress.contains(VpetReadSession.VERSION_LEARN_PROGRESS),
        )
    }

    @Test
    fun invalidPayloadsFailOnceWithInvalidDataAfterMaxAttempts() {
        val harness = Harness(VpetModel.DM20, 0)
        val responder = VpetSimulator.responsesFor(VpetModel.DM20, 3, 4)
        harness.session.start()

        repeat(VpetReadSession.MAX_ATTEMPTS) {
            deliver(harness, corruptDm20Checksum(responder(harness.sent.last())))
        }

        assertEquals(0, harness.listener.results.size)
        assertEquals(1, harness.listener.failures.size)
        val failure = harness.listener.failures.single()
        assertTrue(failure is VpetReadFailure.InvalidData)
        assertEquals(
            "Incomplete or invalid V-Pet response",
            (failure as VpetReadFailure.InvalidData).reason,
        )
        assertEquals(VpetReadSession.MAX_ATTEMPTS, sentCommands(harness).size)
        assertEquals("the last command must be the stop command", VpetDigiRom.STOP_COMMAND, harness.sent.last())
    }

    @Test
    fun dmxPartialReadsAreRejected() {
        for (packetCount in listOf(2, 5)) {
            val harness = Harness(VpetModel.DMX, 4)
            val responder = VpetSimulator.responsesFor(VpetModel.DMX, 4, 5)
            harness.session.start()

            deliver(harness, responder(harness.sent.last()).take(packetCount))
            harness.scheduler.advanceBy(VpetReadSession.PACKET_TIMEOUT_MS)

            assertTrue(
                "DMX with $packetCount of 6 packets must not finish",
                harness.listener.results.isEmpty(),
            )
            assertEquals(
                "DMX with $packetCount of 6 packets must request the read again",
                2,
                sentCommands(harness).size,
            )
        }
    }

    @Test
    fun dmxCompleteReadFinishesWithChecksumValid() {
        val harness = Harness(VpetModel.DMX, 4)
        val responder = VpetSimulator.responsesFor(VpetModel.DMX, 4, 5)
        harness.session.start()

        deliver(harness, responder(harness.sent.last()))

        assertEquals(1, harness.listener.results.size)
        val result = harness.listener.results.single()
        assertEquals(VpetModel.DMX, result.model)
        assertEquals(5, result.index)
        assertTrue(result.checksumValid)
        assertTrue(result.integrityValid)
        assertTrue(harness.listener.failures.isEmpty())
    }

    @Test
    fun pen20PartialReadIsRejected() {
        val harness = Harness(VpetModel.PEN20, 6)
        val responder = VpetSimulator.responsesFor(VpetModel.PEN20, 6, 18)
        harness.session.start()

        deliver(harness, responder(harness.sent.last()).take(5))
        harness.scheduler.advanceBy(VpetReadSession.PACKET_TIMEOUT_MS)

        assertTrue("a partial PEN20 read must not finish", harness.listener.results.isEmpty())
        assertEquals(
            "the session must request the read again",
            2,
            sentCommands(harness).size,
        )
    }

    @Test
    fun penzPartialReadIsRejected() {
        val harness = Harness(VpetModel.PENZ, 6)
        val responder = VpetSimulator.responsesFor(VpetModel.PENZ, 6, 10)
        harness.session.start()

        deliver(harness, responder(harness.sent.last()).take(3))
        harness.scheduler.advanceBy(VpetReadSession.PACKET_TIMEOUT_MS)

        assertTrue("a partial PENZ read must not finish", harness.listener.results.isEmpty())
        assertEquals(
            "the session must request the read again",
            2,
            sentCommands(harness).size,
        )
    }

    @Test
    fun completeValidReadsStillFinishExactlyOnceForEveryModel() {
        val cases = listOf(
            Triple(VpetModel.DM20, 3, 4),
            Triple(VpetModel.DMX, 4, 5),
            Triple(VpetModel.PEN20, 6, 18),
            Triple(VpetModel.PENZ, 6, 10),
            Triple(VpetModel.DMC, 2, 3),
            Triple(VpetModel.PENC, 0, 1),
        )
        for ((model, version, index) in cases) {
            val harness = Harness(model, version)
            val responder = VpetSimulator.responsesFor(model, version, index)
            harness.session.start()
            deliver(harness, responder(harness.sent.last()))

            assertEquals("$model must finish exactly once", 1, harness.listener.results.size)
            assertTrue("$model must not fail", harness.listener.failures.isEmpty())
            val result = harness.listener.results.single()
            assertEquals(model, result.model)
            assertEquals("$model version", version, result.version)
            assertEquals("$model index", index, result.index)
            assertTrue("$model checksum", result.checksumValid)
            assertTrue("$model integrity alias", result.integrityValid)
            assertEquals("$model stop command", VpetDigiRom.STOP_COMMAND, harness.sent.last())

            // A finished read must stay finished (no retry, no duplicated result).
            harness.scheduler.advanceBy(VpetReadSession.REQUEST_TIMEOUT_MS)
            assertEquals("$model must finish only once", 1, harness.listener.results.size)
            assertTrue(harness.listener.failures.isEmpty())
        }
    }

    @Test
    fun integrityValidAliasMirrorsChecksumValid() {
        val partial = VpetReadResult(
            model = VpetModel.DM20,
            version = 3,
            index = 4,
            name = "Greymon",
            stage = 2,
            attribute = 0,
            power = 100,
            payloadHex = "0301 0D0F",
            checksumValid = false,
        )

        assertFalse(partial.integrityValid)
        assertTrue(partial.copy(checksumValid = true).integrityValid)
    }
}
