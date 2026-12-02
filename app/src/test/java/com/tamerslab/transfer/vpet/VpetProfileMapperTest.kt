package com.tamerslab.transfer.vpet

import com.tamerslab.domain.vpet.VpetProfile
import com.tamerslab.domain.vpet.VpetReadSnapshot
import com.tamerslab.domain.vpet.toProfile
import com.tamerslab.transfer.vpet.data.toDomain
import com.tamerslab.transfer.vpet.data.toEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure mapping tests for the V-Pet provenance sidecar (no Room moved to a device test). */
class VpetProfileMapperTest {

    private fun snapshot(
        modelKey: String = "dm20",
        modelLabel: String = "Digital Monster Ver.20th",
        version: Int = 2,
        index: Int = 7,
        name: String? = "Greymon",
        stage: Int? = 3,
        attribute: Int? = 0,
        power: Int? = 42,
        payloadHex: String = "0A0B0C",
        valid: Boolean = true,
        readAtMillis: Long = 1_700_000_000_000L,
    ) = VpetReadSnapshot(
        modelKey = modelKey,
        modelLabel = modelLabel,
        version = version,
        index = index,
        name = name,
        stage = stage,
        attribute = attribute,
        power = power,
        payloadHex = payloadHex,
        valid = valid,
        readAtMillis = readAtMillis,
    )

    @Test
    fun mapsEverySnapshotFieldToItsProfileColumn() {
        val profile = snapshot().toProfile(individualId = "individual-1")

        assertEquals(
            VpetProfile(
                individualId = "individual-1",
                sourceModelKey = "dm20",
                sourceModelLabel = "Digital Monster Ver.20th",
                sourceVersion = 2,
                sourceIndex = 7,
                decodedName = "Greymon",
                stage = 3,
                attribute = 0,
                power = 42,
                payloadHex = "0A0B0C",
                readAtMillis = 1_700_000_000_000L,
                profileFormatVersion = 1,
            ),
            profile,
        )
    }

    @Test
    fun preservesNullDecoderFieldsWithoutInventingValues() {
        val profile = snapshot(name = null, stage = null, attribute = null, power = null)
            .toProfile(individualId = "individual-2")

        assertNull(profile.decodedName)
        assertNull(profile.stage)
        assertNull(profile.attribute)
        assertNull(profile.power)
        assertEquals("0A0B0C", profile.payloadHex)
    }

    @Test
    fun newProfilesStartAtFormatVersionOne() {
        assertEquals(1, snapshot().toProfile("individual-3").profileFormatVersion)
    }

    @Test
    fun entityRoundTripKeepsEveryProfileField() {
        val profile = snapshot().toProfile(individualId = "individual-4")

        assertEquals(profile, profile.toEntity().toDomain())
    }

    @Test
    fun entityRoundTripKeepsNullDecoderFields() {
        val profile = snapshot(
            modelKey = "penc",
            modelLabel = "Pendulum Color",
            version = 0,
            index = 0,
            name = null,
            stage = null,
            attribute = null,
            power = null,
            payloadHex = "",
            readAtMillis = 1_700_000_000_123L,
        ).toProfile(individualId = "individual-5")

        assertEquals(profile, profile.toEntity().toDomain())
    }
}
