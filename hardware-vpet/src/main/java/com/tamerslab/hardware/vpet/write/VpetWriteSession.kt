package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.VpetModel
import com.tamerslab.hardware.vpet.VpetScheduled
import com.tamerslab.hardware.vpet.VpetScheduler

/**
 * Generic write orchestration for the V-Pet transfer feature.
 *
 * The class is transport-agnostic and protocol-agnostic on purpose: it only sequences commands
 * produced by a [VpetWriteEncoder] and reports what really happened. With the shipped
 * [UnverifiedVpetCompatibilityChecker] every attempt ends as [VpetWriteResult.Unsupported] before
 * anything is transmitted; the documented DM20 copy-send path is only reachable through
 * [DocumentedVpetCompatibilityChecker] and an explicit `allowExperimental = true`.
 *
 * Rules enforced here (from `analysis/vpet-rea/WRITE_RESEARCH.md` and
 * `analysis/vpet-rea/WRITE_PROTOCOL_SPEC.md`):
 * - an unsupported/requires-conversion pair is rejected before the first send;
 * - an [VpetCompatibility.Experimental] pair is rejected unless the caller passed
 *   `allowExperimental = true` (explicit user confirmation); that decision is exposed through
 *   [isExperimentalAttempt];
 * - a command is only considered delivered after the transport confirms it ([onCommandAccepted]);
 * - a missing confirmation is a transport failure ([VpetWriteResult.Failed]), never a silent
 *   success;
 * - the best result a transmission alone can produce is [VpetWriteResult.SentUnverified];
 *   [VpetWriteResult.CompletedVerified] requires a [VpetReadBackVerifier] reading the device.
 *
 * Threading: methods synchronize on an internal lock; the listener runs on whichever thread
 * triggered the transition (the caller, or the scheduler thread for timeouts).
 */
class VpetWriteSession(
    val targetModel: VpetModel,
    private val encoder: VpetWriteEncoder?,
    private val send: (String) -> Unit,
    private val scheduler: VpetScheduler,
    private val listener: Listener,
    private val compatibility: VpetCompatibilityChecker = UnverifiedVpetCompatibilityChecker,
    private val allowExperimental: Boolean = false,
) {

    /** Write callbacks; only [onFinished] is mandatory. */
    interface Listener {
        /** Protocol monitor line (`>` prefix for outgoing commands). */
        fun onStatus(line: String) {}

        /** Transmission progress in percent. */
        fun onProgress(percent: Int) {}

        fun onFinished(result: VpetWriteResult)
    }

    private val lock = Any()
    private var active = false
    private var generation = 0
    private var commands: List<String> = emptyList()
    private var nextIndex = 0
    private var timeout: VpetScheduled? = null
    private var experimentalAttempt = false

    /** True while a transfer is in progress. */
    fun isRunning(): Boolean = synchronized(lock) { active }

    /**
     * True when the current/last attempt was allowed through [VpetCompatibility.Experimental]
     * because the caller passed `allowExperimental = true`.
     *
     * It is reset when a new attempt starts, so a caller can record whether a transmission that
     * just finished was experimental (the UI has to keep showing the experimental warning).
     */
    fun isExperimentalAttempt(): Boolean = synchronized(lock) { experimentalAttempt }

    /**
     * Starts one write attempt for [profile].
     *
     * Returns immediately after the compatibility gate; when the pair is unsupported (the case
     * with the shipped checker), or experimental without explicit confirmation, [Listener.onFinished]
     * is called without sending anything.
     */
    fun start(profile: VpetTransferProfile) {
        synchronized(lock) {
            if (active) return
            experimentalAttempt = false
            when (val verdict = compatibility.check(profile, targetModel)) {
                VpetCompatibility.Supported -> Unit
                is VpetCompatibility.Experimental -> {
                    if (!allowExperimental) {
                        finishLocked(
                            VpetWriteResult.Unsupported(
                                verdict.reason + " Explicit experimental confirmation is required.",
                            ),
                        )
                        return
                    }
                    experimentalAttempt = true
                }
                is VpetCompatibility.Unsupported -> {
                    finishLocked(VpetWriteResult.Unsupported(verdict.reason))
                    return
                }
                is VpetCompatibility.RequiresConversion -> {
                    finishLocked(VpetWriteResult.Unsupported(verdict.reason))
                    return
                }
            }
            val encoder = this.encoder
            if (encoder == null) {
                finishLocked(
                    VpetWriteResult.Unsupported(
                        "No validated write encoder is implemented for ${targetModel.displayName}.",
                    ),
                )
                return
            }
            val encoded = try {
                encoder.encode(profile, targetModel)
            } catch (error: RuntimeException) {
                finishLocked(VpetWriteResult.Failed(error.message ?: "Encoder error"))
                return
            }
            if (encoded.isEmpty()) {
                finishLocked(
                    VpetWriteResult.Unsupported(
                        "The encoder produced no commands for ${targetModel.displayName}.",
                    ),
                )
                return
            }
            active = true
            generation += 1
            commands = encoded
            nextIndex = 0
            listener.onStatus("[write: ${encoded.size} command(s) to ${targetModel.displayName}]")
            sendNextLocked()
        }
    }

    /**
     * Transport callback: the current command left the adapter successfully.
     *
     * Until this arrives the session does not release the next command, so a timed-out send can
     * never be followed by the following command in the wrong order.
     */
    fun onCommandAccepted() {
        synchronized(lock) {
            if (!active) return
            cancelTimeoutLocked()
            sendNextLocked()
        }
    }

    /** Cancels the transfer; no result is reported for a cancelled attempt. */
    fun stop() {
        synchronized(lock) {
            if (!active) return
            cancelTimeoutLocked()
            active = false
            generation += 1
            commands = emptyList()
            listener.onStatus("[write cancelled]")
        }
    }

    private fun sendNextLocked() {
        if (!active) return
        if (nextIndex >= commands.size) {
            finishLocked(
                VpetWriteResult.SentUnverified(
                    "All ${commands.size} command(s) were accepted by the adapter; the device " +
                        "contents were not confirmed with a read-back.",
                ),
            )
            return
        }
        val command = commands[nextIndex]
        nextIndex += 1
        listener.onProgress(nextIndex * 100 / commands.size)
        listener.onStatus("> $command")
        send(command)
        armTimeoutLocked()
    }

    private fun armTimeoutLocked() {
        cancelTimeoutLocked()
        val token = generation
        timeout = scheduler.schedule(ACK_TIMEOUT_MS) {
            synchronized(lock) {
                if (!active || token != generation) return@synchronized
                failLocked(
                    "The adapter did not confirm command $nextIndex of ${commands.size} " +
                        "within $ACK_TIMEOUT_MS ms; the transfer result is unknown.",
                )
            }
        }
    }

    private fun failLocked(reason: String) {
        finishLocked(VpetWriteResult.Failed(reason))
    }

    private fun finishLocked(result: VpetWriteResult) {
        cancelTimeoutLocked()
        active = false
        generation += 1
        commands = emptyList()
        listener.onFinished(result)
    }

    private fun cancelTimeoutLocked() {
        timeout?.cancel()
        timeout = null
    }

    internal companion object {
        /**
         * Provisional time to wait for a transport acknowledgement.
         *
         * Not a protocol value: it must be re-measured against real adapters before being used
         * for an actual write implementation.
         */
        const val ACK_TIMEOUT_MS = 4_000L
    }
}
