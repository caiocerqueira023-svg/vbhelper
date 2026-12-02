package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.VpetModel

/**
 * Compatibility checker backed only by **documented** protocols, in contrast to the fully
 * conservative [UnverifiedVpetCompatibilityChecker].
 *
 * Today exactly one write path has documentary evidence: the DM20 copy-send frame derived from
 * DMComm-Python `dm20.py` (`BattleOrCopy`, `MODE_SEND`), see
 * `analysis/vpet-rea/WRITE_PROTOCOL_SPEC.md`. It was never validated on a physical device, so it
 * answers [VpetCompatibility.Experimental] instead of [VpetCompatibility.Supported] — the session
 * will only transmit when the caller explicitly allows experimental writes, and a read-back is
 * still required before anything claims the transfer was verified.
 *
 * Everything else stays blocked:
 * - same family, but no documented builder for that model -> [VpetCompatibility.Unsupported];
 * - same family and model, but the read did not identify a sendable species ->
 *   [VpetCompatibility.Unsupported];
 * - different families -> [VpetCompatibility.RequiresConversion] (no conversion table exists).
 *
 * No protocol is extrapolated from the DM20 frame to another model.
 */
object DocumentedVpetCompatibilityChecker : VpetCompatibilityChecker {

    private const val DM20_EXPERIMENTAL_REASON =
        "DM20 copy-send frame (MODE_SEND) derived from the DMComm dm20.py BattleOrCopy builder; " +
            "not validated on a physical device."

    override fun check(profile: VpetTransferProfile, targetModel: VpetModel): VpetCompatibility {
        val sameFamily = profile.sourceModelKey == targetModel.wireKey
        if (!sameFamily) {
            return VpetCompatibility.RequiresConversion(
                reason = "Transfer from ${profile.sourceModelLabel} to ${targetModel.displayName} " +
                    "needs a per-model field conversion table that has not been researched.",
                requiredMappings = listOf("species/index", "version", "stage", "attribute", "power"),
            )
        }
        if (targetModel != VpetModel.DM20) {
            return VpetCompatibility.Unsupported(
                "No documented write protocol for ${targetModel.displayName} yet.",
            )
        }
        if (!profile.hasSpeciesIdentity ||
            profile.sourceIndex !in Dm20CopyEncoder.MIN_SEND_INDEX..Dm20CopyEncoder.MAX_SEND_INDEX
        ) {
            return VpetCompatibility.Unsupported(
                "The read did not identify a species number that can be sent.",
            )
        }
        return VpetCompatibility.Experimental(DM20_EXPERIMENTAL_REASON)
    }
}
