package com.tamerslab.transfer.ui

import com.tamerslab.gamesave.NativeStatParameters
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.RecordIssue
import com.tamerslab.gamesave.SaveContainer
import com.tamerslab.gamesave.SaveObservation
import com.tamerslab.gamesave.WorldDsSaveReader
import org.junit.Assert.assertEquals
import org.junit.Test

class SaveCopyCollapseTest {
    private fun record(key: String, identity: String?, block: Int?, issues: List<RecordIssue> = emptyList(),
        container: SaveContainer = SaveContainer.PARTY, sequence: Long? = 10) =
        ObservedDigimon(key, container, 1, 4, "Native name", 5, null, 0, issues,
            nativeIdentity = identity,
            nativeParameters = block?.let { NativeStatParameters(1, 2, 3, 4, 5, 6, 7, 8, 9, emptyList(), it, sequence) })

    private fun observation(records: List<ObservedDigimon>, gameId: String = "other", profile: String = "profile") =
        SaveObservation(gameId, profile, 1, "revision", records, emptyList())

    private fun ndsObservation(records: List<ObservedDigimon>, copyIntegrity: Map<Int, Boolean> = emptyMap()) =
        SaveObservation(WorldDsSaveReader.GAME_ID, WorldDsSaveReader.PROFILE, 1, "revision", records, emptyList(),
            copyIntegrity = copyIntegrity)

    @Test fun duplicateCardCopiesCollapseToOneEntryPerIdentity() {
        val first = record("copy:1:record:0", "save-local:7", 1, listOf(RecordIssue.AMBIGUOUS_SAVE_BLOCK))
        val second = record("copy:2:record:0", "save-local:7", 2, listOf(RecordIssue.AMBIGUOUS_SAVE_BLOCK))
        val other = record("copy:1:record:1", "save-local:8", 1, listOf(RecordIssue.AMBIGUOUS_SAVE_BLOCK))
        assertEquals(listOf(first, other), collapseSaveCopies(listOf(first, second, other)))
    }

    @Test fun theRecordWithTheFewestResearchNotesWinsWhicheverCopyCameFirst() {
        val noisy = record("copy:1:record:0", "save-local:7", 1, listOf(RecordIssue.UNKNOWN_NAME_CODES))
        val clean = record("copy:2:record:0", "save-local:7", 2)
        assertEquals(listOf(clean), collapseSaveCopies(listOf(noisy, clean)))
        assertEquals(listOf(clean), collapseSaveCopies(listOf(clean, noisy)))
    }

    @Test fun recordsWithoutACardCopyOrNativeIdentityStayUntouched() {
        val strangerA = record("main:1", null, null, listOf(RecordIssue.MISSING_IDENTITY))
        val strangerB = record("main:2", null, null)
        assertEquals(listOf(strangerA, strangerB), collapseSaveCopies(listOf(strangerA, strangerB)))
    }

    @Test fun theSameIdentityInDifferentContainersIsKeptForFormatsWithoutCopyAuthority() {
        val party = record("copy:1:record:0", "save-local:7", 1, container = SaveContainer.PARTY)
        val farm = record("copy:2:record:5", "save-local:7", 2, container = SaveContainer.FARM)
        assertEquals(listOf(party, farm), shownRecords(observation(listOf(party, farm))))
    }

    @Test fun ndsShowsOnlyTheNewestValidCopyRoster() {
        val olderParty = record("copy:1:record:3", "save-local:7", 1, container = SaveContainer.PARTY, sequence = 10)
        val newestStorage = record("copy:2:record:9", "save-local:7", 2, container = SaveContainer.UNASSIGNED, sequence = 11)
        val view = ndsObservation(listOf(olderParty, newestStorage))
        assertEquals(listOf(newestStorage), shownRecords(view))
        assertEquals(emptyList<ObservedDigimon>(), shownRecords(view, SaveContainer.PARTY))
        assertEquals(listOf(newestStorage), shownRecords(view, SaveContainer.UNASSIGNED))
    }

    @Test fun ndsTiedCopiesUseOneDeterministicRoster() {
        val first = record("copy:1:record:0", "save-local:7", 1)
        val second = record("copy:2:record:0", "save-local:7", 2)
        val view = ndsObservation(listOf(first, second), copyIntegrity = mapOf(1 to true, 2 to true))
        assertEquals(listOf(first), shownRecords(view))
    }

    @Test fun shownKeysMatchTheVisibleList() {
        val first = record("copy:1:record:0", "save-local:7", 1, listOf(RecordIssue.AMBIGUOUS_SAVE_BLOCK))
        val second = record("copy:2:record:0", "save-local:7", 2)
        val untouched = record("main:3", null, null)
        assertEquals(setOf(second.recordKey, untouched.recordKey),
            shownRecordKeys(observation(listOf(first, second, untouched))))
    }
}
