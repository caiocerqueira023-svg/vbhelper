package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.NativeSaveEditors
import com.tamerslab.gamesave.NdsStoryProfiles
import com.tamerslab.gamesave.NdsStorySaveEditors
import com.tamerslab.gamesave.SaveObservation
import com.tamerslab.gamesave.TimeStrangerSaveReader
import com.tamerslab.navigation.TransferGame

/**
 * Game-capability lookup for the transfer UI and repositories. Capabilities come from the
 * registered native save formats/editors, so a second layout never needs a new `gameId == ...`
 * literal in the app.
 */
object TransferGameCapabilities {
    /** Reading a save through the NDS Story copy-authority machinery. */
    fun isNdsStory(observation: SaveObservation): Boolean = NdsStoryProfiles.forObservation(observation) != null

    fun isNdsStoryBinding(gameId: String, formatProfile: String): Boolean =
        NdsStoryProfiles.forGameAndProfile(gameId, formatProfile) != null

    /** A game entry that can display a roster because a registered reader/format exists. */
    fun readsStorySave(game: TransferGame): Boolean =
        game.nativeGameId?.let { gameId ->
            NdsStoryProfiles.forGameId(gameId) != null ||
                gameId == TimeStrangerSaveReader.GAME_ID ||
                gameId == com.tamerslab.gamesave.CyberSleuthSaveReader.GAME_ID
        } == true

    /** Kept for callers that specifically mean the NDS Story titles. */
    fun readsNdsStory(game: TransferGame): Boolean =
        game.nativeGameId?.let { NdsStoryProfiles.forGameId(it) } != null

    /** A game entry with a native writer/editor (send/move destination). */
    fun hasNativeWriter(game: TransferGame?): Boolean =
        game?.nativeGameId?.let { NativeSaveEditors.forGame(it) != null } == true

    fun writerProfile(game: TransferGame?) =
        game?.nativeGameId?.let { gameId -> NdsStorySaveEditors.all.firstOrNull { it.profile.gameId == gameId } }

    /** Game ids whose writer is wired into the app-level move/send repositories. */
    private val wiredWriterGameIds: Set<String> = setOf(NdsStoryProfiles.WORLD_DS.gameId,
        NdsStoryProfiles.DAWN_DUSK.gameId, NdsStoryProfiles.LOST_EVOLUTION.gameId,
        TimeStrangerSaveReader.GAME_ID, com.tamerslab.gamesave.CyberSleuthSaveReader.GAME_ID)

    /** Games whose native removal/admission writer is enabled. */
    private val wiredMoverGameIds: Set<String> = setOf(NdsStoryProfiles.WORLD_DS.gameId,
        NdsStoryProfiles.DAWN_DUSK.gameId, NdsStoryProfiles.LOST_EVOLUTION.gameId,
        TimeStrangerSaveReader.GAME_ID, com.tamerslab.gamesave.CyberSleuthSaveReader.GAME_ID)

    /**
     * Native containers a send can target for [game], in the established per-title order. The
     * editor itself decides which containers a layout can insert into, so a title without a farm
     * table never offers farm placement.
     */
    fun sendDestinations(game: TransferGame?): List<com.tamerslab.gamesave.SaveContainer> {
        val editor = game?.nativeGameId?.let { NativeSaveEditors.forGame(it) } ?: return emptyList()
        val ordered = when (game.nativeGameId) {
            NdsStoryProfiles.LOST_EVOLUTION.gameId -> listOf(
                com.tamerslab.gamesave.SaveContainer.FARM,
                com.tamerslab.gamesave.SaveContainer.PARTY,
                com.tamerslab.gamesave.SaveContainer.BANK,
            )
            com.tamerslab.gamesave.CyberSleuthSaveReader.GAME_ID -> listOf(
                com.tamerslab.gamesave.SaveContainer.PARTY,
                com.tamerslab.gamesave.SaveContainer.BANK,
                com.tamerslab.gamesave.SaveContainer.FARM,
            )
            else -> listOf(
                com.tamerslab.gamesave.SaveContainer.PARTY,
                com.tamerslab.gamesave.SaveContainer.BANK,
                com.tamerslab.gamesave.SaveContainer.FARM,
            )
        }
        return ordered.filter { editor.supportsContainer(it) }
    }

    /** Default destination used when the player does not pick one. */
    fun defaultSendDestination(game: TransferGame?): com.tamerslab.gamesave.SaveContainer? =
        sendDestinations(game).firstOrNull()

    fun hasWiredWriter(game: TransferGame?): Boolean =
        game?.nativeGameId?.let { it in wiredWriterGameIds } == true && hasNativeWriter(game)

    /** Whether native removal/admission is enabled for [game] (send may still be enabled). */
    fun hasWiredMover(game: TransferGame?): Boolean =
        game?.nativeGameId?.let { it in wiredMoverGameIds } == true && hasNativeWriter(game)
}
