package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.VpetReadResult

/**
 * Outcome of one write attempt.
 *
 * The states mirror `analysis/vpet-rea/WRITE_RESEARCH.md` §5.4: the UI must never show
 * "transfer complete" only because the adapter accepted bytes. [CompletedVerified] is the only
 * state that claims the data is on the device, and it requires a read-back confirmation.
 */
sealed interface VpetWriteResult {
    /** A read-back read confirmed the expected fields on the target device. */
    data object CompletedVerified : VpetWriteResult

    /**
     * Every command was accepted by the transport, but the device state could not be confirmed.
     * This is **not** a success claim about the device contents.
     */
    data class SentUnverified(val reason: String) : VpetWriteResult

    /** Transport/protocol error. */
    data class Failed(val reason: String) : VpetWriteResult

    /** No validated protocol/conversion exists for this source and target pair. */
    data class Unsupported(val reason: String) : VpetWriteResult

    /** A read-back happened and the device does not match what was sent. */
    data class VerificationMismatch(val reasons: List<String>) : VpetWriteResult
}

/** Result of comparing an expected profile with a fresh read of the target device. */
sealed interface VpetWriteVerification {
    /** Every field that can be verified matched. */
    data object Confirmed : VpetWriteVerification

    /** The device answered but at least one verifiable field differs. */
    data class Mismatch(val reasons: List<String>) : VpetWriteVerification

    /** The read-back could not be interpreted (no read, hidden species, unsupported model...). */
    data class Inconclusive(val reason: String) : VpetWriteVerification
}

/** Maps a verifier verdict onto the write result shown to the user. */
fun VpetWriteVerification.toWriteResult(): VpetWriteResult = when (this) {
    VpetWriteVerification.Confirmed -> VpetWriteResult.CompletedVerified
    is VpetWriteVerification.Mismatch -> VpetWriteResult.VerificationMismatch(reasons)
    is VpetWriteVerification.Inconclusive -> VpetWriteResult.SentUnverified(reason)
}

/**
 * Compares what was expected on the device with a fresh read of it.
 *
 * Implementations must compare only fields that are actually verifiable through a read
 * (`model`, `version`, `index`, `name`, `stage`); a field the read never carries is not a
 * mismatch, it is simply unverified.
 */
fun interface VpetReadBackVerifier {
    fun verify(expected: VpetTransferProfile, readBack: VpetReadResult): VpetWriteVerification
}
