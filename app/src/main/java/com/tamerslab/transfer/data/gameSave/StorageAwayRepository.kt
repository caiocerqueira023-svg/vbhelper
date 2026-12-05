package com.tamerslab.transfer.data.gameSave

import com.tamerslab.transfer.data.AwayCharacterRow
import com.tamerslab.data.database.AppDatabase
import com.tamerslab.domain.transfer.ExternalIndividualBinding
import com.tamerslab.domain.transfer.LinkedGameSave
import com.tamerslab.gamesave.ObservedDigimon
import com.tamerslab.gamesave.identityEvidenceKey
import com.tamerslab.species.CanonicalSpeciesDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** A native record still resident in a linked save that has no Tamers Lab representation. */
data class AwayNativeRecord(
    val sourceId: String,
    val sourceLabel: String,
    val gameId: String,
    val recordKey: String,
    val name: String,
    val species: CanonicalSpeciesDto?,
)

/** Read-only away listing: browsing never imports, binds or creates a partner. */
class StorageAwayRepository(
    private val db: AppDatabase,
    private val sources: LinkedGameSaveRepository,
    private val presentation: NativeSpeciesPresentationRepository,
) {
    fun observeAwayCharacters(): Flow<List<AwayCharacterRow>> =
        db.nativeMaterializationDao().observeAwayCharacters()

    val nativeRecords: Flow<List<AwayNativeRecord>> = sources.sources.map { views ->
        val bound = db.nativeGameArchiveDao().allBindings().map(::bindingKey).toSet()
        views.flatMap { view ->
            val observation = view.observation ?: return@flatMap emptyList()
            val species = presentation.sources(view)
            val authority = com.tamerslab.gamesave.NdsStoryCopySelection.authoritativeCopy(observation)
            observation.records
                .filter { bindingKey(view.source, it) !in bound }
                // Both save copies are listed once per native identity; the newest copy wins.
                .groupBy { it.appIdentity() }
                .map { (_, copies) ->
                    copies.firstOrNull { it.nativeParameters?.saveBlock == authority }
                        ?: copies.minBy { it.nativeParameters?.saveBlock ?: Int.MAX_VALUE }
                }
                .map { record ->
                    AwayNativeRecord(
                        sourceId = view.source.sourceId,
                        sourceLabel = view.source.label,
                        gameId = observation.gameId,
                        recordKey = record.recordKey,
                        name = record.storedName.ifBlank { record.recordKey },
                        species = species[record.recordKey]?.species,
                    )
                }
        }
    }.flowOn(Dispatchers.IO)

    private fun bindingKey(binding: ExternalIndividualBinding): String =
        "${binding.sourceId}|${binding.documentKey}|${binding.nativeIdentity}"

    private fun bindingKey(source: LinkedGameSave, record: ObservedDigimon): String =
        "${source.sourceId}|${source.documentKey}|${record.appIdentity()}"
}

/** Mirrors [VerifiedSnapshotImportProfile.nativeIdentity] so unbound records are detected exactly. */
internal fun ObservedDigimon.appIdentity(): String =
    identityEvidenceKey()?.removePrefix("candidate:") ?: identityCandidate.toString()
