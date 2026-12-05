package com.tamerslab.gamesave

import org.junit.Assert.*
import org.junit.Test

class WorldDsCopySelectionTest {
    private fun record(copy: Int, sequence: Long? = null) = ObservedDigimon("copy:$copy:record:0", SaveContainer.PARTY, 1, 20,
        "Test", 3, null, 0, listOf(RecordIssue.AMBIGUOUS_SAVE_BLOCK),
        nativeRecordBase64 = "AQID", nativeIdentity = "save-local:7",
        nativeParameters = NativeStatParameters(100, 110, 20, 25, 30, 30, 30, 30, 25, List(8) { 0 }, copy, sequence))
    private val observation = SaveObservation(WorldDsSaveReader.GAME_ID, WorldDsSaveReader.PROFILE, 1,
        "revision", listOf(record(1), record(2)), listOf(ObservationNotice.SAVE_BLOCK_SELECTION_REQUIRED),
        SaveCapabilities(canImportSnapshot = true, provisionalSnapshotCopy = true))

    @Test fun theMostRecentlyWrittenCopyIsTheNewestCopy() {
        val sequenced = observation.copy(records = listOf(record(1, 10), record(2, 11)))
        assertEquals(2, WorldDsCopySelection.latestCopy(sequenced))
        assertEquals(1, WorldDsCopySelection.latestCopy(sequenced.copy(records = listOf(record(1, 12), record(2, 11)))))
    }

    @Test fun equalCountersResolveDeterministicallyToTheLowestCopy() {
        val tied = observation.copy(records = listOf(record(1, 11), record(2, 11)))
        assertEquals(1, WorldDsCopySelection.latestCopy(tied))
        assertNull(WorldDsCopySelection.latestCopy(observation))
        assertNull(WorldDsCopySelection.latestCopy(observation.copy(gameId = "other")))
    }

    @Test fun aCopyWithABrokenIntegrityHeaderIsNeverTheChoice() {
        val newerButBroken = observation.copy(records = listOf(record(1, 10), record(2, 11)),
            copyIntegrity = mapOf(1 to true, 2 to false))
        assertEquals(1, WorldDsCopySelection.latestCopy(newerButBroken))
        assertEquals(1, WorldDsCopySelection.latestCopy(newerButBroken.copy(records = listOf(record(1, 11), record(2, 11)))))
        assertEquals(2, WorldDsCopySelection.latestCopy(newerButBroken.copy(copyIntegrity = emptyMap())))
    }

    @Test fun theNewestValidCopyIsAuthoritativeWithoutAnyUserReview() {
        val sequenced = observation.copy(records = listOf(record(1, 10), record(2, 11)))
        assertEquals(2, WorldDsCopySelection.authoritativeCopy(sequenced))
        assertEquals(2, WorldDsCopySelection.latestCopy(sequenced))
        assertEquals(listOf("copy:2:record:0"), WorldDsCopySelection.recordsForCopy(sequenced, 2).map { it.recordKey })
        assertEquals(listOf("copy:1:record:0"), WorldDsCopySelection.recordsForCopy(sequenced, 1).map { it.recordKey })
    }

    @Test fun tiedCopiesStillOfferOneUsableAuthority() {
        val tied = observation.copy(records = listOf(record(1, 11), record(2, 11)))
        assertEquals(1, WorldDsCopySelection.authoritativeCopy(tied))
        assertEquals(listOf("copy:1:record:0"), WorldDsCopySelection.recordsForCopy(tied, 1).map { it.recordKey })
    }

    @Test fun formatsWithoutWriteCountersHaveNoCopyAuthority() {
        assertNull(WorldDsCopySelection.authoritativeCopy(observation))
        assertNull(WorldDsCopySelection.authoritativeCopy(observation.copy(gameId = "other")))
    }
}
