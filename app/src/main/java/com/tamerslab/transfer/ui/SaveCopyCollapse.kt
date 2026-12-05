package com.tamerslab.transfer.ui

import com.tamerslab.gamesave.NdsStoryCopySelection
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.SaveContainer
import com.tamerslab.gamesave.SaveObservation
import com.tamerslab.transfer.data.gameSave.TransferGameCapabilities

/**
 * The roster the transfer screens show for one save. The game writes the same save into two card
 * copies, so an observation still contains both; only the newest valid copy is a roster the player
 * recognized. Older stale copies never appear as duplicate entries and never carry a review state.
 *
 * Observations without a copy authority (single-slot formats) keep the first entry per identity.
 */
internal fun collapseSaveCopies(
    records: List<ObservedDigimon>,
    uniqueIdentityAcrossContainers: Boolean = false,
): List<ObservedDigimon> {
    val shown = mutableListOf<ObservedDigimon>()
    val shownAt = mutableMapOf<String, Int>()
    for (record in records) {
        val identity = record.nativeIdentity
        val block = record.nativeParameters?.saveBlock
        if (identity.isNullOrBlank() || block == null) { shown += record; continue }
        val key = if (uniqueIdentityAcrossContainers) identity else "${record.container}:$identity"
        val existing = shownAt[key]
        if (existing == null) {
            shownAt[key] = shown.size
            shown += record
        } else if (record.issues.size < shown[existing].issues.size) {
            shown[existing] = record
        }
    }
    return shown
}

/** The records a workspace screen shows: exactly the newest valid save copy, owned records only. */
internal fun shownRecords(observation: SaveObservation, container: SaveContainer? = null): List<ObservedDigimon> {
    val authority = NdsStoryCopySelection.authoritativeCopy(observation)
    val visible = if (authority != null) NdsStoryCopySelection.recordsForCopy(observation, authority)
        else collapseSaveCopies(observation.records, TransferGameCapabilities.isNdsStory(observation))
    return visible.filter { record ->
        (container == null || record.container == container) &&
            record.issues.none {
                it == com.tamerslab.gamesave.RecordIssue.INACTIVE_BOUNDARY ||
                    it == com.tamerslab.gamesave.RecordIssue.INACTIVE_TAIL
            }
    }
}

/** Every record key a list actually shows; selections outside it can never reach a preview. */
internal fun shownRecordKeys(observation: SaveObservation): Set<String> =
    shownRecords(observation).map { it.recordKey }.toSet()
