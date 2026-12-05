package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.ObservedDigimon

/**
 * The Complete Edition save file contains two separate story rosters: Cyber Sleuth and Hacker's
 * Memory. The native record key already namespaces them (`cs:...` / `hm:...`); the transfer
 * workspace uses this scope so the two stories are never presented as one roster.
 */
internal enum class CyberSleuthStory(val recordKeyPrefix: String) {
    CYBER_SLEUTH("cs:"),
    HACKERS_MEMORY("hm:");

    companion object {
        fun of(record: ObservedDigimon): CyberSleuthStory? {
            val key = record.recordKey
            return entries.firstOrNull { key.startsWith(it.recordKeyPrefix) }
        }

        fun counts(records: List<ObservedDigimon>): Map<CyberSleuthStory, Int> =
            records.mapNotNull(::of).groupingBy { it }.eachCount()

        /** The story to open first: the populated one, Cyber Sleuth when both have members. */
        fun default(counts: Map<CyberSleuthStory, Int>): CyberSleuthStory =
            if ((counts[HACKERS_MEMORY] ?: 0) > (counts[CYBER_SLEUTH] ?: 0)) HACKERS_MEMORY
            else CYBER_SLEUTH
    }
}
