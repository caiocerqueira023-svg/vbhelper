package com.tamerslab.gamesave

/**
 * Format-neutral registry of native save editors. Writer repositories resolve one editor by the
 * observation's (gameId, formatProfile, codecVersion) triple instead of branching on game ids.
 */
object NativeSaveEditors {
    val all: List<NativeSaveEditor> = NdsStorySaveEditors.all + listOf(
        TimeStrangerSaveEditor,
        CyberSleuthSaveEditor,
    )

    fun forObservation(observation: SaveObservation): NativeSaveEditor? =
        all.firstOrNull { it.matches(observation) }

    fun forGame(gameId: String): NativeSaveEditor? = all.firstOrNull { it.gameId == gameId }

    fun forTriple(gameId: String, formatProfile: String, codecVersion: Int): NativeSaveEditor? =
        all.firstOrNull { it.matches(gameId, formatProfile, codecVersion) }

    private fun NativeSaveEditor.matches(observation: SaveObservation): Boolean =
        matches(observation.gameId, observation.formatProfile, observation.codecVersion)

    private fun NativeSaveEditor.matches(gameId: String, formatProfile: String, codecVersion: Int): Boolean =
        this.gameId == gameId && this.formatProfile == formatProfile && this.codecVersion == codecVersion
}
