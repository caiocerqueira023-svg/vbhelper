package com.tamerslab.hardware.vpet.write

import com.tamerslab.hardware.vpet.VpetModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the documented compatibility matrix: only the DM20 copy-send path may leave the app, and
 * only as [VpetCompatibility.Experimental]. Everything else stays blocked.
 */
class VpetCompatibilityMatrixTest {

    private fun profile(
        modelKey: String = "dm20",
        modelLabel: String = "Digital Monster Ver.20th",
        index: Int = 4,
        version: Int = 3,
    ): VpetTransferProfile = VpetTransferProfile(
        sourceModelKey = modelKey,
        sourceModelLabel = modelLabel,
        sourceVersion = version,
        sourceIndex = index,
        name = "Greymon",
        stage = 2,
        attribute = 0,
        power = 100,
        payloadHex = "0301 0D0F 030E 010E 000E 640E 000E 000E 000E 0000",
        readAtMillis = 1_700_000_000_000L,
    )

    @Test
    fun dm20ToDm20WithSpeciesIdentityIsExperimentalOnly() {
        val verdict = DocumentedVpetCompatibilityChecker.check(profile(), VpetModel.DM20)

        assertTrue("the documented DM20 frame must not be claimed as validated", verdict is VpetCompatibility.Experimental)
        val reason = (verdict as VpetCompatibility.Experimental).reason
        assertTrue(reason.contains("DMComm"))
        assertTrue(reason.contains("not validated", ignoreCase = true))
    }

    @Test
    fun dm20ToDm20WithoutSpeciesIdentityIsUnsupported() {
        val verdict = DocumentedVpetCompatibilityChecker.check(profile(index = 0), VpetModel.DM20)

        assertTrue(verdict is VpetCompatibility.Unsupported)
        assertEquals(
            "The read did not identify a species number that can be sent.",
            (verdict as VpetCompatibility.Unsupported).reason,
        )
    }

    @Test
    fun dm20ToDm20WithIndexOutsideTheRosterIsUnsupported() {
        for (index in listOf(134, 200, 999)) {
            val verdict = DocumentedVpetCompatibilityChecker.check(profile(index = index), VpetModel.DM20)
            assertTrue("index $index", verdict is VpetCompatibility.Unsupported)
        }
    }

    @Test
    fun dm20ToDmxRequiresAConversionTable() {
        val verdict = DocumentedVpetCompatibilityChecker.check(profile(), VpetModel.DMX)

        assertTrue(verdict is VpetCompatibility.RequiresConversion)
        val conversion = verdict as VpetCompatibility.RequiresConversion
        assertTrue(conversion.requiredMappings.isNotEmpty())
        assertTrue(conversion.reason.contains("conversion", ignoreCase = true))
    }

    @Test
    fun otherSameFamilyModelsHaveNoDocumentedWriteProtocol() {
        for ((model, label) in listOf(
            VpetModel.DMX to "Digimon X",
            VpetModel.PEN20 to "Pendulum Ver.20th",
            VpetModel.PENZ to "Pendulum Z",
            VpetModel.DMC to "Digital Monster Color",
            VpetModel.PENC to "Pendulum Color",
        )) {
            val verdict = DocumentedVpetCompatibilityChecker.check(
                profile(modelKey = model.wireKey, modelLabel = label),
                model,
            )
            assertTrue("${model.displayName} must stay unsupported", verdict is VpetCompatibility.Unsupported)
            val reason = (verdict as VpetCompatibility.Unsupported).reason
            assertTrue(reason.contains(model.displayName))
            assertTrue(reason.contains("No documented write protocol"))
        }
    }

    @Test
    fun differentFamiliesRequireConversionEvenWhenTheSourceHasIdentity() {
        val dmxSource = profile(modelKey = "dmx", modelLabel = "Digimon X", index = 4)

        val verdict = DocumentedVpetCompatibilityChecker.check(dmxSource, VpetModel.DM20)

        assertTrue(verdict is VpetCompatibility.RequiresConversion)
        assertTrue(
            "no cross-model conversion may be invented",
            (verdict as VpetCompatibility.RequiresConversion).requiredMappings.contains("species/index"),
        )
    }

    @Test
    fun checkerImplementsTheSharedInterface() {
        val checker: VpetCompatibilityChecker = DocumentedVpetCompatibilityChecker
        assertTrue(checker.check(profile(), VpetModel.DM20) is VpetCompatibility.Experimental)
    }
}
