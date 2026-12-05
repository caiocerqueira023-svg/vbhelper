package com.tamerslab.gamesave

/**
 * Copy authority for every registered NDS Story layout: the newest valid copy the game wrote.
 *
 * The app never asks the player to choose between the two card copies. Every writer updates every
 * populated copy, so the only job here is to decide which roster to display and which copy a
 * removal or repair treats as authoritative.
 */
object NdsStoryCopySelection {
    /**
     * The copy the game wrote last, from the save counter at the profile's sequence offset. A copy
     * whose integrity header does not match its bytes is ignored, matching the game's fallback
     * policy. Observations without a registered profile return null.
     *
     * A tie is not automatically ambiguous: the engine itself can produce one. Writing into an
     * erased slot stores counter 1 (the erased counter wraps), so a save edited by VBHelper to
     * counter 1 and then re-saved by the game into its empty slot ends with **both** slots at 1.
     * Every writer here updates all populated copies, so either choice preserves the roster; the
     * lowest copy is returned deterministically.
     */
    fun latestCopy(observation: SaveObservation): Int? {
        if (!NdsStoryProfiles.isNdsStory(observation)) return null
        val sequences = observation.records.mapNotNull { record ->
            val parameters = record.nativeParameters ?: return@mapNotNull null
            if (observation.copyIntegrity[parameters.saveBlock] == false) return@mapNotNull null
            val sequence = parameters.saveSequence ?: return@mapNotNull null
            parameters.saveBlock to sequence
        }.groupBy({ it.first }, { it.second }).mapValues { (_, values) -> values.max() }
        if (sequences.isEmpty()) return null
        val newest = sequences.values.max()
        return sequences.filterValues { it == newest }.keys.min()
    }

    /**
     * The copy moves and admissions obey. It is always the newest valid copy; null only when the
     * observation has no registered NDS Story profile or no copy exposes a write sequence.
     */
    fun authoritativeCopy(observation: SaveObservation): Int? = latestCopy(observation)

    fun recordsForCopy(observation: SaveObservation, copy: Int): List<ObservedDigimon> =
        observation.records.filter { it.nativeParameters?.saveBlock == copy }
}
