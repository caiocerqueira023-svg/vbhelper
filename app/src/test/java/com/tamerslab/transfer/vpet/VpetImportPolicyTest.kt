package com.tamerslab.transfer.vpet

import com.tamerslab.domain.vpet.VpetPendingReason
import org.junit.Assert.assertEquals
import org.junit.Test

class VpetImportPolicyTest {

    @Test
    fun knownSpeciesWithAllowedParticipationCreatesANewIndividual() {
        val plan = VpetImportPolicy.plan(
            snapshotValid = true,
            decodedName = "Agumon",
            canonicalId = "digimon.agumon",
            canonicalName = "Agumon",
            participationAllowed = true,
        )
        assertEquals(VpetImportPolicy.SpeciesPlan.CreateIndividual("digimon.agumon"), plan)
    }

    @Test
    fun invalidReadWithAKnownSpeciesIsRejected() {
        // Integrity is checked first: a resolvable, allowed species still cannot create a partner.
        val plan = VpetImportPolicy.plan(
            snapshotValid = false,
            decodedName = "Agumon",
            canonicalId = "digimon.agumon",
            canonicalName = "Agumon",
            participationAllowed = true,
        )
        assertEquals(VpetImportPolicy.SpeciesPlan.RejectInvalid, plan)
    }

    @Test
    fun invalidReadWithAnUnknownSpeciesIsRejectedInsteadOfKeptPending() {
        val plan = VpetImportPolicy.plan(
            snapshotValid = false,
            decodedName = "Mysterymon",
            canonicalId = null,
            canonicalName = null,
            participationAllowed = true,
        )
        assertEquals(VpetImportPolicy.SpeciesPlan.RejectInvalid, plan)
    }

    @Test
    fun invalidReadStaysRejectedWhenParticipationIsBlocked() {
        val plan = VpetImportPolicy.plan(
            snapshotValid = false,
            decodedName = "Greymon",
            canonicalId = "digimon.greymon",
            canonicalName = "Greymon",
            participationAllowed = false,
        )
        assertEquals(VpetImportPolicy.SpeciesPlan.RejectInvalid, plan)
    }

    @Test
    fun unknownSpeciesKeepsTheDecodedNameAsPendingProvenance() {
        val plan = VpetImportPolicy.plan(
            snapshotValid = true,
            decodedName = "Mysterymon",
            canonicalId = null,
            canonicalName = null,
            participationAllowed = true,
        )
        assertEquals(
            VpetImportPolicy.SpeciesPlan.KeepPending(VpetPendingReason.UNKNOWN_SPECIES, "Mysterymon"),
            plan,
        )
    }

    @Test
    fun readWithoutANameStaysPendingWithAnEmptyProvenanceName() {
        val plan = VpetImportPolicy.plan(
            snapshotValid = true,
            decodedName = null,
            canonicalId = null,
            canonicalName = null,
            participationAllowed = true,
        )
        assertEquals(
            VpetImportPolicy.SpeciesPlan.KeepPending(VpetPendingReason.UNKNOWN_SPECIES, ""),
            plan,
        )
    }

    @Test
    fun blankCanonicalIdCountsAsUnknownEvenWhenANameWasDecoded() {
        val plan = VpetImportPolicy.plan(
            snapshotValid = true,
            decodedName = "Agumon",
            canonicalId = "  ",
            canonicalName = "Agumon",
            participationAllowed = true,
        )
        assertEquals(
            VpetImportPolicy.SpeciesPlan.KeepPending(VpetPendingReason.UNKNOWN_SPECIES, "Agumon"),
            plan,
        )
    }

    @Test
    fun blockedParticipationKeepsTheResolvedNameAsThePendingReason() {
        val plan = VpetImportPolicy.plan(
            snapshotValid = true,
            decodedName = "Greymon",
            canonicalId = "digimon.greymon",
            canonicalName = "Greymon",
            participationAllowed = false,
        )
        assertEquals(
            VpetImportPolicy.SpeciesPlan.KeepPending(VpetPendingReason.PARTICIPATION_BLOCKED, "Greymon"),
            plan,
        )
    }

    @Test
    fun blockedParticipationFallsBackToTheCanonicalIdWhenTheNameIsBlank() {
        val plan = VpetImportPolicy.plan(
            snapshotValid = true,
            decodedName = "Greymon",
            canonicalId = "digimon.greymon",
            canonicalName = " ",
            participationAllowed = false,
        )
        assertEquals(
            VpetImportPolicy.SpeciesPlan.KeepPending(
                VpetPendingReason.PARTICIPATION_BLOCKED,
                "digimon.greymon",
            ),
            plan,
        )
    }

    @Test
    fun repeatedReadsAlwaysPlanANewIndividual() {
        // PLAN.md D4: the policy is stateless, so importing the same read again still creates a
        // brand-new individual instead of returning a previously imported one.
        val first = VpetImportPolicy.plan(
            snapshotValid = true,
            decodedName = "Agumon",
            canonicalId = "digimon.agumon",
            canonicalName = "Agumon",
            participationAllowed = true,
        )
        val second = VpetImportPolicy.plan(
            snapshotValid = true,
            decodedName = "Agumon",
            canonicalId = "digimon.agumon",
            canonicalName = "Agumon",
            participationAllowed = true,
        )
        assertEquals(VpetImportPolicy.SpeciesPlan.CreateIndividual("digimon.agumon"), first)
        assertEquals(first, second)
    }
}
