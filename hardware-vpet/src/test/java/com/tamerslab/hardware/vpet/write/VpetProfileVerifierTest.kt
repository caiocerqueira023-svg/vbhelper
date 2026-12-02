package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.VpetModel
import com.tamerslab.hardware.vpet.VpetReadResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the read-back verifier contract: compare only what a read can carry, report missing
 * optional values as unverified (never as a mismatch), and never confirm a hidden species.
 */
class VpetProfileVerifierTest {

    private fun expected(
        modelKey: String = "dm20",
        modelLabel: String = "Digital Monster Ver.20th",
        version: Int = 3,
        index: Int = 4,
        name: String? = "Greymon",
        stage: Int? = 2,
        attribute: Int? = 0,
        power: Int? = 100,
    ): VpetTransferProfile = VpetTransferProfile(
        sourceModelKey = modelKey,
        sourceModelLabel = modelLabel,
        sourceVersion = version,
        sourceIndex = index,
        name = name,
        stage = stage,
        attribute = attribute,
        power = power,
        payloadHex = "0301 0D0F 030E 010E 000E 640E 000E 000E 000E 0000",
        readAtMillis = 1_700_000_000_000L,
    )

    private fun readBack(
        model: VpetModel = VpetModel.DM20,
        version: Int = 3,
        index: Int = 4,
        name: String? = "Greymon",
        stage: Int? = 2,
        attribute: Int? = 0,
        power: Int? = 100,
    ): VpetReadResult = VpetReadResult(
        model = model,
        version = version,
        index = index,
        name = name,
        stage = stage,
        attribute = attribute,
        power = power,
        payloadHex = "0301 0D0F 030E 010E 000E 640E 000E 000E 000E 0000",
        checksumValid = true,
    )

    @Test
    fun fullMatchIsConfirmed() {
        assertEquals(
            VpetWriteVerification.Confirmed,
            VpetProfileReadBackVerifier.verify(expected(), readBack()),
        )
    }

    @Test
    fun versionIndexAndNameMismatchesAreListed() {
        val verdict = VpetProfileReadBackVerifier.verify(
            expected(),
            readBack(version = 4, index = 5, name = "Agumon"),
        )

        assertTrue(verdict is VpetWriteVerification.Mismatch)
        val reasons = (verdict as VpetWriteVerification.Mismatch).reasons
        assertEquals(3, reasons.size)
        assertTrue(reasons.any { it.startsWith("version:") })
        assertTrue(reasons.any { it.startsWith("species index:") })
        assertTrue(reasons.any { it.startsWith("name:") })
        assertTrue(reasons.any { it.contains("Greymon") })
    }

    @Test
    fun stageAttributeAndPowerMismatchesAreAlsoListed() {
        val verdict = VpetProfileReadBackVerifier.verify(
            expected(),
            readBack(stage = 3, attribute = 2, power = 90),
        )

        assertTrue(verdict is VpetWriteVerification.Mismatch)
        val reasons = (verdict as VpetWriteVerification.Mismatch).reasons
        assertEquals(3, reasons.size)
        assertTrue(reasons.any { it.startsWith("stage:") })
        assertTrue(reasons.any { it.startsWith("attribute:") })
        assertTrue(reasons.any { it.startsWith("power:") })
    }

    @Test
    fun hiddenSpeciesOnReadBackIsInconclusive() {
        val verdict = VpetProfileReadBackVerifier.verify(expected(), readBack(index = 0, name = null))

        assertEquals(
            VpetWriteVerification.Inconclusive("The device hid its species; the transfer cannot be compared."),
            verdict,
        )
    }

    @Test
    fun differentModelIsInconclusive() {
        val verdict = VpetProfileReadBackVerifier.verify(expected(), readBack(model = VpetModel.DMX))

        assertTrue(verdict is VpetWriteVerification.Inconclusive)
        assertTrue((verdict as VpetWriteVerification.Inconclusive).reason.contains("Digimon X"))
    }

    @Test
    fun expectedWithoutSpeciesIdentityIsInconclusive() {
        val verdict = VpetProfileReadBackVerifier.verify(expected(index = 0), readBack())

        assertTrue(verdict is VpetWriteVerification.Inconclusive)
    }

    @Test
    fun powerIsIgnoredWhenTheReadBackDoesNotCarryIt() {
        assertEquals(
            "missing power must not be reported as a mismatch",
            VpetWriteVerification.Confirmed,
            VpetProfileReadBackVerifier.verify(expected(), readBack(power = null)),
        )
    }

    @Test
    fun absentOptionalFieldsAreNotMismatches() {
        val verdict = VpetProfileReadBackVerifier.verify(
            expected(),
            readBack(name = null, stage = null, attribute = null, power = null),
        )

        assertEquals(VpetWriteVerification.Confirmed, verdict)
    }

    @Test
    fun nameIsOnlyComparedWhenBothSidesCarryOne() {
        assertEquals(
            VpetWriteVerification.Confirmed,
            VpetProfileReadBackVerifier.verify(expected(name = null), readBack(name = "Agumon")),
        )
        assertEquals(
            VpetWriteVerification.Confirmed,
            VpetProfileReadBackVerifier.verify(expected(), readBack(name = null)),
        )
    }

    @Test
    fun expectedOptionalFieldsDoNotFailWhenReadBackOmitsThem() {
        assertEquals(
            VpetWriteVerification.Confirmed,
            VpetProfileReadBackVerifier.verify(
                expected(stage = 5, attribute = 3, power = 150),
                readBack(stage = null, attribute = null, power = null),
            ),
        )
    }
}
