package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.FakeVpetScheduler
import com.tamerslab.hardware.vpet.VpetModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Write-path contract tests.
 *
 * These tests pin the *gates* around a future transfer, not any protocol command: the shipped
 * compatibility checker answers unsupported for every pair, so no implementation may send a byte.
 */
class VpetWriteSessionTest {

    private class Recorder : VpetWriteSession.Listener {
        val statuses = ArrayList<String>()
        val progress = ArrayList<Int>()
        val results = ArrayList<VpetWriteResult>()

        override fun onStatus(line: String) {
            statuses.add(line)
        }

        override fun onProgress(percent: Int) {
            progress.add(percent)
        }

        override fun onFinished(result: VpetWriteResult) {
            results.add(result)
        }
    }

    private class Harness(
        model: VpetModel,
        compatibility: VpetCompatibilityChecker = UnverifiedVpetCompatibilityChecker,
        encoder: VpetWriteEncoder? = null,
        allowExperimental: Boolean = false,
    ) {
        val scheduler = FakeVpetScheduler()
        val sent = ArrayList<String>()
        val listener = Recorder()
        val session = VpetWriteSession(
            targetModel = model,
            encoder = encoder,
            send = { command -> sent.add(command) },
            scheduler = scheduler,
            listener = listener,
            compatibility = compatibility,
            allowExperimental = allowExperimental,
        )
    }

    private fun profile(
        modelKey: String = "dm20",
        modelLabel: String = "Digital Monster Ver.20th",
    ): VpetTransferProfile = VpetTransferProfile(
        sourceModelKey = modelKey,
        sourceModelLabel = modelLabel,
        sourceVersion = 3,
        sourceIndex = 4,
        name = "Greymon",
        stage = 2,
        attribute = 0,
        power = 100,
        payloadHex = "0301 0D0F 030E 010E 000E 640E 000E 000E 000E 0000",
        readAtMillis = 1_700_000_000_000L,
    )

    private class FixedEncoder(private val commands: List<String>) : VpetWriteEncoder {
        override fun encode(profile: VpetTransferProfile, targetModel: VpetModel): List<String> = commands
    }

    private class ThrowingEncoder : VpetWriteEncoder {
        override fun encode(profile: VpetTransferProfile, targetModel: VpetModel): List<String> =
            error("no protocol")
    }

    private object Supported : VpetCompatibilityChecker {
        override fun check(profile: VpetTransferProfile, targetModel: VpetModel): VpetCompatibility =
            VpetCompatibility.Supported
    }

    private object Experimental : VpetCompatibilityChecker {
        override fun check(profile: VpetTransferProfile, targetModel: VpetModel): VpetCompatibility =
            VpetCompatibility.Experimental(
                "DM20 copy-send frame derived from DMComm dm20.py; not validated on a physical device.",
            )
    }

    @Test
    fun shippedCheckerRejectsSameModelBeforeSending() {
        val harness = Harness(VpetModel.DM20)

        harness.session.start(profile())

        assertEquals(1, harness.listener.results.size)
        assertTrue(harness.listener.results.single() is VpetWriteResult.Unsupported)
        assertTrue("nothing may be transmitted", harness.sent.isEmpty())
        assertFalse(harness.session.isRunning())
    }

    @Test
    fun shippedCheckerRequestsAConversionTableForAnotherModel() {
        val harness = Harness(VpetModel.DMX)

        harness.session.start(profile())

        val result = harness.listener.results.single()
        assertTrue(result is VpetWriteResult.Unsupported)
        assertTrue(
            "the reason must mention the missing conversion",
            (result as VpetWriteResult.Unsupported).reason.contains("conversion"),
        )
        assertTrue(harness.sent.isEmpty())
    }

    @Test
    fun requiringConversionAlsoBlocksTheTransfer() {
        val converter = object : VpetCompatibilityChecker {
            override fun check(profile: VpetTransferProfile, targetModel: VpetModel): VpetCompatibility =
                VpetCompatibility.RequiresConversion("needs mapping", listOf("stage"))
        }
        val harness = Harness(VpetModel.DM20, converter, FixedEncoder(listOf("ignored")))

        harness.session.start(profile())

        assertTrue(harness.listener.results.single() is VpetWriteResult.Unsupported)
        assertTrue(harness.sent.isEmpty())
    }

    @Test
    fun supportedPairWithoutEncoderIsStillUnsupported() {
        val harness = Harness(VpetModel.DM20, Supported, encoder = null)

        harness.session.start(profile())

        assertTrue(harness.listener.results.single() is VpetWriteResult.Unsupported)
        assertTrue(harness.sent.isEmpty())
    }

    @Test
    fun commandsAreReleasedOnlyAfterTheTransportConfirmsThePreviousOne() {
        val harness = Harness(VpetModel.DM20, Supported, FixedEncoder(listOf("cmd-1", "cmd-2")))

        harness.session.start(profile())
        assertEquals(listOf("cmd-1"), harness.sent.toList())
        assertTrue(harness.session.isRunning())

        harness.session.onCommandAccepted()
        assertEquals(listOf("cmd-1", "cmd-2"), harness.sent.toList())
        assertTrue("the second command is still unconfirmed", harness.listener.results.isEmpty())

        harness.session.onCommandAccepted()
        assertEquals(1, harness.listener.results.size)
        val result = harness.listener.results.single()
        assertTrue("transmission alone must never claim success", result is VpetWriteResult.SentUnverified)
        assertEquals(2, harness.sent.size)
        assertFalse(harness.session.isRunning())
        assertEquals(listOf(50, 100), harness.listener.progress.toList())
    }

    @Test
    fun missingAcknowledgementFailsAfterTheTimeout() {
        val harness = Harness(VpetModel.DM20, Supported, FixedEncoder(listOf("cmd-1", "cmd-2")))

        harness.session.start(profile())
        harness.scheduler.advanceBy(VpetWriteSession.ACK_TIMEOUT_MS - 1)
        assertTrue(harness.listener.results.isEmpty())

        harness.scheduler.advanceBy(1)
        assertEquals(1, harness.listener.results.size)
        assertTrue(harness.listener.results.single() is VpetWriteResult.Failed)
        assertEquals("cmd-1", harness.sent.single())

        // A late transport callback must not resume a failed transfer.
        harness.session.onCommandAccepted()
        assertEquals("cmd-1", harness.sent.single())
        assertEquals(1, harness.listener.results.size)
    }

    @Test
    fun stopCancelsTheTransferWithoutReportingAResult() {
        val harness = Harness(VpetModel.DM20, Supported, FixedEncoder(listOf("cmd-1", "cmd-2")))

        harness.session.start(profile())
        harness.session.stop()
        harness.scheduler.advanceBy(VpetWriteSession.ACK_TIMEOUT_MS)

        assertTrue(harness.listener.results.isEmpty())
        assertFalse(harness.session.isRunning())
        harness.session.onCommandAccepted()
        assertTrue(harness.listener.results.isEmpty())
        assertEquals("cmd-1", harness.sent.single())
    }

    @Test
    fun encoderFailureIsReportedAsAFailedWrite() {
        val harness = Harness(VpetModel.DM20, Supported, ThrowingEncoder())

        harness.session.start(profile())

        val result = harness.listener.results.single()
        assertTrue(result is VpetWriteResult.Failed)
        assertTrue(harness.sent.isEmpty())
    }

    @Test
    fun emptyEncoderOutputIsUnsupported() {
        val harness = Harness(VpetModel.DM20, Supported, FixedEncoder(emptyList()))

        harness.session.start(profile())

        assertTrue(harness.listener.results.single() is VpetWriteResult.Unsupported)
        assertTrue(harness.sent.isEmpty())
    }

    @Test
    fun readBackVerdictsMapToTheDocumentedWriteStates() {
        assertTrue(VpetWriteVerification.Confirmed.toWriteResult() is VpetWriteResult.CompletedVerified)

        val mismatch = VpetWriteVerification.Mismatch(listOf("index")).toWriteResult()
        assertTrue(mismatch is VpetWriteResult.VerificationMismatch)
        assertEquals(listOf("index"), (mismatch as VpetWriteResult.VerificationMismatch).reasons)

        val inconclusive = VpetWriteVerification.Inconclusive("hidden species").toWriteResult()
        assertTrue(inconclusive is VpetWriteResult.SentUnverified)
    }

    @Test
    fun hiddenSpeciesIndexIsNotTreatedAsIdentity() {
        val hidden = profile().copy(sourceIndex = 0)
        assertFalse(hidden.hasSpeciesIdentity)
        assertTrue(profile().hasSpeciesIdentity)
    }

    @Test
    fun experimentalPairIsRejectedWithoutExplicitConfirmation() {
        val harness = Harness(VpetModel.DM20, Experimental, FixedEncoder(listOf("frame")))

        harness.session.start(profile())

        assertEquals(1, harness.listener.results.size)
        val result = harness.listener.results.single()
        assertTrue(result is VpetWriteResult.Unsupported)
        assertTrue(
            "the rejection must state that an explicit confirmation is required",
            (result as VpetWriteResult.Unsupported).reason.contains("Explicit experimental confirmation is required."),
        )
        assertTrue("nothing may be transmitted without the confirmation", harness.sent.isEmpty())
        assertFalse(harness.session.isExperimentalAttempt())
        assertFalse(harness.session.isRunning())
    }

    @Test
    fun experimentalPairIsSentAfterExplicitConfirmation() {
        val harness = Harness(
            VpetModel.DM20,
            Experimental,
            FixedEncoder(listOf("frame")),
            allowExperimental = true,
        )

        harness.session.start(profile())

        assertEquals(listOf("frame"), harness.sent.toList())
        assertTrue("the attempt must be flagged as experimental", harness.session.isExperimentalAttempt())
        assertTrue(harness.session.isRunning())
        assertTrue("transmission alone must not report a result yet", harness.listener.results.isEmpty())

        harness.session.onCommandAccepted()

        assertEquals(1, harness.listener.results.size)
        assertTrue(
            "an experimental transmission still ends unverified",
            harness.listener.results.single() is VpetWriteResult.SentUnverified,
        )
        assertTrue(harness.session.isExperimentalAttempt())
        assertFalse(harness.session.isRunning())
    }

    @Test
    fun nonExperimentalPairsDoNotSetTheExperimentalFlag() {
        val harness = Harness(VpetModel.DM20, Supported, FixedEncoder(listOf("cmd-1")))

        harness.session.start(profile())

        assertFalse(harness.session.isExperimentalAttempt())
        assertEquals(listOf("cmd-1"), harness.sent.toList())
    }

    @Test
    fun experimentalFlagIsResetWhenANewAttemptStarts() {
        val checker = object : VpetCompatibilityChecker {
            var experimental = true
            override fun check(profile: VpetTransferProfile, targetModel: VpetModel): VpetCompatibility =
                if (experimental) {
                    VpetCompatibility.Experimental("community frame")
                } else {
                    VpetCompatibility.Supported
                }
        }
        val harness = Harness(VpetModel.DM20, checker, FixedEncoder(listOf("cmd-1")), allowExperimental = true)

        harness.session.start(profile())
        assertTrue(harness.session.isExperimentalAttempt())
        harness.session.onCommandAccepted()
        assertTrue(harness.session.isExperimentalAttempt())

        checker.experimental = false
        harness.session.start(profile())
        assertFalse("a new attempt must recompute the flag", harness.session.isExperimentalAttempt())
        harness.session.onCommandAccepted()
        assertEquals(2, harness.listener.results.size)
        assertFalse(harness.session.isExperimentalAttempt())
    }
}
