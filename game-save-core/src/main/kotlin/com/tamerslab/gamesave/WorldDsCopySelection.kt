package com.tamerslab.gamesave

/**
 * World DS copy authority facade over [NdsStoryCopySelection]. The newest valid copy is always
 * authoritative; the player is never asked to review or choose a save copy.
 */
object WorldDsCopySelection {
    fun latestCopy(observation: SaveObservation): Int? = NdsStoryCopySelection.latestCopy(observation)

    fun authoritativeCopy(observation: SaveObservation): Int? = NdsStoryCopySelection.authoritativeCopy(observation)

    fun recordsForCopy(observation: SaveObservation, copy: Int): List<ObservedDigimon> =
        NdsStoryCopySelection.recordsForCopy(observation, copy)
}
