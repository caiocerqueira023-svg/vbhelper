package com.tamerslab.transfer.data.gameSave

import com.tamerslab.domain.personality.DigimonPersonalityType
import com.tamerslab.gamesave.*
import org.junit.Assert.*
import org.junit.Test

class VerifiedSnapshotImportProfileTest {
    private val profile = VerifiedSnapshotImportProfile("fixture", "fixture-v1", 1, "controlled-fixture-id-v1",
        mapOf(16 to DigimonPersonalityType.COMPASSIONATE))
    private val record = ObservedDigimon("main:1", SaveContainer.PARTY, 1, 10, "Name", 42, 16,
        123, nativeRecordBase64 = "AQID")
    private val observation = SaveObservation("fixture", "fixture-v1", 1, "a".repeat(64), listOf(record),
        emptyList(), SaveCapabilities(canImportSnapshot = true))

    @Test fun explicitNativeNumbersMapWithoutEnumOrdinals() {
        assertEquals(DigimonPersonalityType.COMPASSIONATE, profile.personality(record))
        assertEquals("123", profile.nativeIdentity(record))
    }
    @Test fun gameProfileAndCodecMustAllMatch() {
        assertTrue(profile.matches(observation))
        assertFalse(profile.matches(observation.copy(gameId = "other")))
        assertFalse(profile.matches(observation.copy(formatProfile = "other")))
        assertFalse(profile.matches(observation.copy(codecVersion = 2)))
    }
    @Test fun unmappedPersonalityIsNotRandomized() {
        assertThrows(IllegalArgumentException::class.java) { profile.personality(record.copy(personalityId = 99)) }
    }
    @Test fun zeroIdentityCannotBecomeAPermanentBinding() {
        assertThrows(IllegalArgumentException::class.java) { profile.nativeIdentity(record.copy(identityCandidate = 0)) }
    }
    @Test fun productionSnapshotPolicyDoesNotClaimVerifiedNativeIdentityOrFarmSupport() {
        val policy = GameImportAcquisitionRepository.productionProfiles.single { it.gameId == TimeStrangerSaveReader.GAME_ID }
        assertTrue(policy.provisionalIdentity)
        assertEquals("time-stranger-record-hash-v1", policy.identityScheme)
        assertEquals(setOf(SaveContainer.PARTY, SaveContainer.BANK, SaveContainer.FARM),
            policy.allowedSnapshotContainers)
        assertEquals(TimeStrangerSaveReader.GAME_ID, policy.gameId)
        val cs = GameImportAcquisitionRepository.productionProfiles.single {
            it.gameId == com.tamerslab.gamesave.CyberSleuthSaveReader.GAME_ID
        }
        assertTrue(cs.provisionalIdentity)
        assertTrue(cs.appPersonalityOnly)
        assertEquals(setOf(SaveContainer.PARTY, SaveContainer.BANK, SaveContainer.FARM),
            cs.allowedSnapshotContainers)
    }
    @Test fun lostEvolutionProfileImportsPartyAndFarmResidents() {
        val policy = GameImportAcquisitionRepository.productionProfiles.single {
            it.gameId == NdsStoryProfiles.LOST_EVOLUTION.gameId
        }
        assertEquals(NdsStoryProfiles.LOST_EVOLUTION.formatProfile, policy.formatProfile)
        assertEquals(1, policy.codecVersion)
        assertEquals("le-source-local-v1", policy.identityScheme)
        assertTrue(policy.provisionalIdentity)
        assertTrue(policy.appPersonalityOnly)
        assertFalse(policy.crossSourceIdentityReview)
        assertEquals(setOf(SaveContainer.PARTY, SaveContainer.FARM), policy.allowedSnapshotContainers)
        assertEquals(1..99, policy.nativeLevelRange)
        val farmRecord = record.copy(container = SaveContainer.FARM, nativeIdentity = "save-local:30405f00000001e")
        assertEquals("native:save-local:30405f00000001e", policy.nativeIdentity(farmRecord))
    }

    @Test fun profileRejectsMissingVerificationMetadata() {
        assertThrows(IllegalArgumentException::class.java) {
            VerifiedSnapshotImportProfile("fixture", "fixture-v1", 1, "", emptyMap())
        }
    }
    @Test fun worldDsAppPersonalityIsAppOnlyStableAndNeverInventedAsNative() {
        val policy = GameImportAcquisitionRepository.productionProfiles.single { it.gameId == WorldDsSaveReader.GAME_ID }
        val native = record.copy(personalityId = null, nativeIdentity = "save-local:7")
        assertTrue(policy.appPersonalityOnly)
        assertFalse(policy.crossSourceIdentityReview)
        // App-personality-only formats ignore the native field entirely (absent or another game's id).
        assertTrue(policy.supportsPersonality(native))
        assertTrue(policy.supportsPersonality(record))
        assertEquals(policy.initialAppPersonality(native, "individual"), policy.initialAppPersonality(native, "individual"))
        assertNull(native.personalityId)
        assertTrue(policy.provisionalIdentity)
        assertEquals(setOf(SaveContainer.PARTY), policy.allowedSnapshotContainers)
        assertEquals(1..99, policy.nativeLevelRange)
    }
}
