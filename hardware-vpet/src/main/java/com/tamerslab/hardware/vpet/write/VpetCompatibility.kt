package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.VpetModel

/**
 * Verdict of a source-profile -> target-device compatibility check.
 *
 * The check exists so no caller can assume that a read from one model can be written to another
 * (or even to the same model) without evidence. Implementations must answer [Unsupported] or
 * [RequiresConversion] unless a documented protocol exists for the pair; [Experimental] is the
 * only "may be attempted" answer for documented-but-not-hardware-validated protocols, and it
 * still requires explicit confirmation and a read-back verification.
 */
sealed interface VpetCompatibility {
    /** The pair is documented and validated: a write may be attempted. */
    data object Supported : VpetCompatibility

    /**
     * The pair has a documented but **not physically validated** write protocol.
     *
     * A frame derived from community reference code counts as experimental until it has been
     * observed on real hardware. Callers must show this reason and ask for explicit confirmation
     * before transmitting; [VpetWriteSession] refuses the attempt unless it was constructed with
     * `allowExperimental = true`. Even then, a transmission alone only ends as
     * [VpetWriteResult.SentUnverified]; a read-back is required for [VpetWriteResult.CompletedVerified].
     */
    data class Experimental(val reason: String) : VpetCompatibility

    /** The pair is not possible with current knowledge. */
    data class Unsupported(val reason: String) : VpetCompatibility

    /** The pair may be possible after field conversion, but no conversion table exists yet. */
    data class RequiresConversion(
        val reason: String,
        val requiredMappings: List<String> = emptyList(),
    ) : VpetCompatibility
}

/** Decides whether a read profile may be written to [targetModel]. */
interface VpetCompatibilityChecker {
    fun check(profile: VpetTransferProfile, targetModel: VpetModel): VpetCompatibility
}

/**
 * Conservative default used by the app: **every** pair is unsupported.
 *
 * Rationale (see `analysis/vpet-rea/WRITE_RESEARCH.md`):
 * - no write/transfer command has been recovered or validated for any of the six models;
 * - a read payload is not a write command and must never be replayed as one;
 * - same-model copies still need the source Digimon to be in a state the device accepts.
 *
 * This object exists so the gate is explicit in code instead of being forgotten upstream. The
 * documented DM20 copy-send protocol is exposed separately by [DocumentedVpetCompatibilityChecker]
 * so that callers must opt in to it.
 */
object UnverifiedVpetCompatibilityChecker : VpetCompatibilityChecker {
    override fun check(profile: VpetTransferProfile, targetModel: VpetModel): VpetCompatibility {
        val sameModel = profile.sourceModelKey == targetModel.wireKey
        return when {
            sameModel -> VpetCompatibility.Unsupported(
                "No validated write protocol for ${targetModel.displayName} yet; " +
                    "only the read operation is implemented and tested.",
            )

            else -> VpetCompatibility.RequiresConversion(
                reason = "Transfer from ${profile.sourceModelLabel} to ${targetModel.displayName} " +
                    "needs a per-model field conversion table that has not been researched.",
                requiredMappings = listOf("species/index", "version", "stage", "attribute", "power"),
            )
        }
    }
}
