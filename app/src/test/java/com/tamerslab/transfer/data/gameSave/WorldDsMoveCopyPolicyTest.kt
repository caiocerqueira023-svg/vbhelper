package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.NativeStatParameters
import com.tamerslab.gamesave.NdsStoryCopySelection
import com.tamerslab.gamesave.NdsStoryProfiles
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.RecordIssue
import com.tamerslab.gamesave.SaveContainer
import com.tamerslab.gamesave.SaveObservation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldDsMoveCopyPolicyTest {
    private fun record(block: Int, identity: String?, base64: String?, container: SaveContainer = SaveContainer.PARTY,
        issues: List<RecordIssue> = emptyList(), sequence: Long? = null): ObservedDigimon =
        ObservedDigimon("copy:$block:record:0", container, 1, 20, "Agumon", 3, null, 0, issues,
            nativeRecordBase64 = base64, nativeIdentity = identity,
            nativeParameters = NativeStatParameters(1, 2, 3, 4, 5, 6, 7, 8, 9, emptyList(), block, sequence))

    private fun observation(records: List<ObservedDigimon>,
        copyIntegrity: Map<Int, Boolean> = emptyMap()) = SaveObservation(
        "digimon_world_ds_nds", "world-ds-usa-drastic-raw-v1", 1, "r", records,
        emptyList(), copyIntegrity = copyIntegrity)

    private val recordBase = "AAAA"

    @Test fun everyNativeContainerIsRemovableWhateverTheResearchFlagsSay() {
        val party = record(1, "save-local:7", recordBase)
        val farm = record(1, "save-local:8", recordBase, container = SaveContainer.FARM)
        val storage = record(1, "save-local:9", recordBase, container = SaveContainer.UNASSIGNED)
        assertTrue(WorldDsMoveRecordPolicy.removable(party))
        assertTrue(WorldDsMoveRecordPolicy.removable(farm))
        assertTrue(WorldDsMoveRecordPolicy.removable(storage))
        assertTrue(WorldDsMoveRecordPolicy.removable(farm.copy(issues = listOf(RecordIssue.FARM_OWNERSHIP_UNVERIFIED))))
        assertTrue(WorldDsMoveRecordPolicy.removable(party.copy(issues = listOf(RecordIssue.GUEST_RECORD,
            RecordIssue.IMPLAUSIBLE_VALUES))))
        assertFalse(WorldDsMoveRecordPolicy.removable(party.copy(nativeIdentity = null)))
        assertTrue(NdsStoryProfiles.LOST_EVOLUTION.farmRecordsMovable)
        assertFalse(NdsStoryProfiles.WORLD_DS.farmRecordsMovable)
        val secondFarm = record(1, "save-local:10", recordBase, container = SaveContainer.FARM)
        assertTrue(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(farm, secondFarm), farm))
        assertFalse(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(farm), farm))
    }

    @Test fun newestValidCopyWinsEvenWhenOlderCopiesDiffer() {
        val older = record(1, "save-local:7", recordBase, sequence = 10)
        val newest = record(2, "save-local:7", "BBBB", issues = listOf(RecordIssue.AMBIGUOUS_SAVE_BLOCK), sequence = 11)
        val raw = observation(listOf(older, newest), copyIntegrity = mapOf(1 to true, 2 to true))
        val resolved = WorldDsMoveCopyPolicy.resolve(raw, older)
        assertNotNull(resolved)
        assertEquals("copy:2:record:0", resolved!!.recordKey)
        assertEquals("BBBB", resolved.nativeRecordBase64)
        assertFalse(WorldDsMoveCopyPolicy.onlyOutsideAuthority(raw, older))
    }

    @Test fun tiedCopiesResolveToTheLowestCopyDeterministically() {
        val first = record(1, "save-local:7", recordBase, sequence = 11)
        val second = record(2, "save-local:7", "BBBB", sequence = 11)
        val raw = observation(listOf(first, second), copyIntegrity = mapOf(1 to true, 2 to true))
        assertEquals(1, NdsStoryCopySelection.authoritativeCopy(raw))
        assertEquals("copy:1:record:0", WorldDsMoveCopyPolicy.resolve(raw, first)?.recordKey)
    }

    @Test fun aDigimonOnlyInAnOlderCopyResolvesToNoAuthority() {
        val older = record(1, "save-local:7", recordBase, sequence = 10)
        val newestOther = record(2, "save-local:8", "BBBB", sequence = 11)
        val raw = observation(listOf(older, newestOther), copyIntegrity = mapOf(1 to true, 2 to true))
        assertNull(WorldDsMoveCopyPolicy.resolve(raw, older))
        assertTrue(WorldDsMoveCopyPolicy.onlyOutsideAuthority(raw, older))
    }

    @Test fun lastMemberSafetyIgnoresAnOlderCopy() {
        val olderOther = record(1, "save-local:8", recordBase, sequence = 10)
        val newestTarget = record(2, "save-local:7", recordBase, sequence = 11)
        val raw = observation(listOf(olderOther, newestTarget), copyIntegrity = mapOf(1 to true, 2 to true))
        assertFalse(WorldDsMoveRecordPolicy.keepsUsableRecord(raw, newestTarget))
    }

    @Test fun admissionNeedsAFreePartySlotInTheAuthoritativeCopy() {
        val target = record(2, "save-local:7", recordBase, sequence = 11)
        val full = (0 until 7).map { index ->
            record(2, "save-local:${8 + index}", recordBase, sequence = 11).copy(recordKey = "copy:2:record:${index + 1}")
        }
        val raw = observation(listOf(target) + full, copyIntegrity = mapOf(2 to true))
        assertFalse(WorldDsMoveRecordPolicy.hasFreePartySlot(raw, target))
    }

    @Test fun identitiesWithoutNativeKeysHaveNoAuthority() {
        val chosen = record(1, null, null)
        assertNull(WorldDsMoveCopyPolicy.resolve(observation(listOf(chosen)), chosen))
        assertFalse(WorldDsMoveRecordPolicy.removable(chosen))
    }

    @Test fun recordsWithoutExactBytesAreNotResolved() {
        val chosen = record(1, "save-local:7", null)
        assertNull(WorldDsMoveCopyPolicy.resolve(observation(listOf(chosen)), chosen))
    }

    @Test fun recordsOnlyCountOncePerIdentityForLastMemberSafety() {
        val ambiguous = listOf(RecordIssue.AMBIGUOUS_SAVE_BLOCK)
        val partyA = record(1, "save-local:7", recordBase, SaveContainer.PARTY, ambiguous)
        val partyACopy = partyA.copy(recordKey = "copy:2:record:0", nativeParameters = NativeStatParameters(1, 2, 3, 4, 5, 6, 7, 8, 9, emptyList(), 2))
        val storage = record(1, "save-local:25", recordBase, SaveContainer.UNASSIGNED,
            listOf(RecordIssue.UNASSIGNED_LOCATION, RecordIssue.AMBIGUOUS_SAVE_BLOCK)).copy(recordKey = "copy:1:record:1")
        assertTrue(WorldDsMoveRecordPolicy.removable(partyACopy))
        assertFalse(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(partyA, partyACopy), partyA))
        assertTrue(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(partyA, partyACopy, storage), storage))
        assertFalse(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(partyA, partyACopy, storage), partyA))
        assertFalse(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(storage, storage.copy(recordKey = "copy:2:record:1")), storage))
    }

    @Test fun aMoveMustLeaveOneUsableDigimonAndAPartyMoveKeepsThePartyNonEmpty() {
        val partyA = record(1, "save-local:7", recordBase)
        val partyB = record(1, "save-local:12", recordBase).copy(recordKey = "copy:1:record:1")
        val storage = record(1, "save-local:25", recordBase, SaveContainer.UNASSIGNED,
            listOf(RecordIssue.UNASSIGNED_LOCATION)).copy(recordKey = "copy:1:record:2")
        assertTrue(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(partyA, partyB), partyA))
        assertFalse(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(partyA), partyA))
        assertTrue(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(partyA, storage), storage))
        assertFalse(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(partyA, storage), partyA))
        assertFalse(WorldDsMoveRecordPolicy.keepsUsableRecord(listOf(storage), storage))
    }
}
