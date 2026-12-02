package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.VpetReadResult

/**
 * Read-back verifier: compares the profile that was sent with a fresh read of the target device.
 *
 * Only fields a read can actually carry are compared (`VpetReadResult`):
 * - **version**: always compared (every model reports it);
 * - **species index**: always compared, except that index 0 is [VpetWriteVerification.Inconclusive]
 *   because the device refused to reveal its species;
 * - **name**: compared only when both the expected profile and the read-back decoded one;
 * - **stage** and **attribute**: compared only when both sides carry a value;
 * - **power**: compared only when both sides carry a value.
 *
 * A field the read-back does not carry is simply *unverified*, never a mismatch: this verifier
 * must not invent a failure from missing table data. A different model, a hidden species or an
 * expected profile without a species identity makes the comparison impossible, which is reported
 * as [VpetWriteVerification.Inconclusive] (the write session maps it to
 * [VpetWriteResult.SentUnverified], not to a confirmed transfer).
 */
object VpetProfileReadBackVerifier : VpetReadBackVerifier {

    override fun verify(expected: VpetTransferProfile, readBack: VpetReadResult): VpetWriteVerification {
        val expectedModelKey = expected.sourceModelKey.trim().lowercase()
        if (readBack.model.wireKey != expectedModelKey) {
            return VpetWriteVerification.Inconclusive(
                "The read-back came from ${readBack.model.displayName}, not from " +
                    "${expected.sourceModelLabel}; the transfer cannot be compared.",
            )
        }
        if (!expected.hasSpeciesIdentity) {
            return VpetWriteVerification.Inconclusive(
                "The expected profile does not identify a species; the transfer cannot be compared.",
            )
        }
        if (readBack.index == 0) {
            return VpetWriteVerification.Inconclusive(
                "The device hid its species; the transfer cannot be compared.",
            )
        }

        val reasons = ArrayList<String>()
        if (readBack.version != expected.sourceVersion) {
            reasons.add("version: expected ${expected.sourceVersion}, read back ${readBack.version}")
        }
        if (readBack.index != expected.sourceIndex) {
            reasons.add("species index: expected ${expected.sourceIndex}, read back ${readBack.index}")
        }
        if (expected.name != null && readBack.name != null && expected.name != readBack.name) {
            reasons.add("name: expected \"${expected.name}\", read back \"${readBack.name}\"")
        }
        if (expected.stage != null && readBack.stage != null && expected.stage != readBack.stage) {
            reasons.add("stage: expected ${expected.stage}, read back ${readBack.stage}")
        }
        if (expected.attribute != null && readBack.attribute != null &&
            expected.attribute != readBack.attribute
        ) {
            reasons.add("attribute: expected ${expected.attribute}, read back ${readBack.attribute}")
        }
        if (expected.power != null && readBack.power != null && expected.power != readBack.power) {
            reasons.add("power: expected ${expected.power}, read back ${readBack.power}")
        }
        return if (reasons.isEmpty()) {
            VpetWriteVerification.Confirmed
        } else {
            VpetWriteVerification.Mismatch(reasons)
        }
    }
}
