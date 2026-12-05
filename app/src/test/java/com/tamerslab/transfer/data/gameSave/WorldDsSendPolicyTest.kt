package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.NativeStatParameters
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.RecordIssue
import com.tamerslab.gamesave.SaveContainer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldDsSendPolicyTest {
    private fun record(container: SaveContainer, issues: List<RecordIssue>, base64: String? = "AAAA",
        identity: String? = "save-local:25"): ObservedDigimon =
        ObservedDigimon("copy:1:record:0", container, 1, 20, "Poyomon", 3, null, 0, issues,
            nativeRecordBase64 = base64, nativeIdentity = identity,
            nativeParameters = NativeStatParameters(1, 2, 3, 4, 5, 6, 7, 8, 9, emptyList(), 1))

    @Test fun everyContainerIsReturnable() {
        assertTrue(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.PARTY, emptyList())))
        assertTrue(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.UNASSIGNED, listOf(RecordIssue.UNASSIGNED_LOCATION))))
        assertTrue(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.FARM, emptyList())))
        assertTrue(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.BANK, emptyList())))
    }

    @Test fun researchFlagsNeverBlockAReturn() {
        assertTrue(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.UNASSIGNED,
            listOf(RecordIssue.UNASSIGNED_LOCATION, RecordIssue.IMPLAUSIBLE_VALUES))))
        assertTrue(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.PARTY,
            listOf(RecordIssue.UNKNOWN_NAME_CODES))))
        assertTrue(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.UNASSIGNED,
            listOf(RecordIssue.UNASSIGNED_LOCATION, RecordIssue.GUEST_RECORD))))
        assertTrue(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.PARTY,
            listOf(RecordIssue.CONFLICTING_LOCATION))))
        assertTrue(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.FARM,
            listOf(RecordIssue.FARM_OWNERSHIP_UNVERIFIED))))
    }

    @Test fun recordsWithoutExactBytesOrIdentityAreNeverReturnable() {
        assertFalse(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.PARTY, emptyList(), base64 = null)))
        assertFalse(WorldDsSendPolicy.nativeReturnable(record(SaveContainer.PARTY, emptyList(), identity = null)))
    }
}
