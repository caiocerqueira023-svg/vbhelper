package com.tamerslab.transfer.vpet

import com.tamerslab.domain.vpet.VpetProfile
import com.tamerslab.domain.vpet.VpetWriteCandidate
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Display-label tests for the write candidate list.
 *
 * Pure JVM: the label must never depend on Room, on the adapter or on a connected device, because
 * the write panel renders candidates before any transfer is possible.
 */
class VpetWriteCandidateLabelTest {

    private fun profile(
        decodedName: String?,
        individualId: String = "individual-1",
        modelLabel: String = "Digital Monster Ver.20th",
        index: Int = 4,
    ) = VpetProfile(
        individualId = individualId,
        sourceModelKey = "dm20",
        sourceModelLabel = modelLabel,
        sourceVersion = 2,
        sourceIndex = index,
        decodedName = decodedName,
        stage = 3,
        attribute = 0,
        power = 42,
        payloadHex = "0A0B0C",
        readAtMillis = 1_700_000_000_000L,
    )

    @Test
    fun decodedNameIsTrimmedAndUsedAsTheLabel() {
        assertEquals("Greymon", writeCandidateLabel(profile(decodedName = "  Greymon  ")))
    }

    @Test
    fun nullNameFallsBackToTheModelAndSpeciesNumber() {
        assertEquals(
            "Digital Monster Ver.20th #4",
            writeCandidateLabel(profile(decodedName = null)),
        )
    }

    @Test
    fun blankNameFallsBackToTheModelAndSpeciesNumber() {
        assertEquals(
            "Digital Monster Ver.20th #4",
            writeCandidateLabel(profile(decodedName = "   ")),
        )
    }

    @Test
    fun candidateKeepsTheIndividualIdThatOwnsTheProvenance() {
        val source = profile(decodedName = null, individualId = "individual-42")

        val candidate = VpetWriteCandidate(
            individualId = source.individualId,
            displayName = writeCandidateLabel(source),
            profile = source,
        )

        assertEquals("individual-42", candidate.individualId)
        assertEquals(candidate.individualId, candidate.profile.individualId)
        assertEquals("Digital Monster Ver.20th #4", candidate.displayName)
    }
}
