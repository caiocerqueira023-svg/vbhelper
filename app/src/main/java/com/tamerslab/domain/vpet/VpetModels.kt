package com.tamerslab.domain.vpet

import kotlinx.coroutines.flow.Flow

/**
 * One decoded V-Pet read, before any species identity is resolved.
 *
 * [modelKey] is the protocol wire key (`dm20`, `dmx`, `pen20`, `penz`, `dmc`, `penc`) and
 * [payloadHex] is the raw payload kept for display/logging only (PLAN.md D4). [valid] carries
 * the decoder checksum verdict; reads are persisted even when the species is unknown (D7).
 */
data class VpetReadSnapshot(
    val modelKey: String,
    val modelLabel: String,
    val version: Int,
    val index: Int,
    val name: String?,
    val stage: Int?,
    val attribute: Int?,
    val power: Int?,
    val payloadHex: String,
    val valid: Boolean,
    val readAtMillis: Long,
)

/** Why a decoded read could not become a Storage partner yet (PLAN.md D7). */
enum class VpetPendingReason {
    /** The bundled catalog does not know the decoded name; the user can map it later. */
    UNKNOWN_SPECIES,

    /** The species is known but the collection participation gate blocks the import. */
    PARTICIPATION_BLOCKED,
}

/**
 * A decoded read kept outside Room until the user maps it to a canonical species or discards it.
 * [blockedSpeciesName] preserves the decoded (or resolved) name shown as provenance.
 */
data class VpetPendingRead(
    val id: String,
    val snapshot: VpetReadSnapshot,
    val reason: VpetPendingReason,
    val blockedSpeciesName: String,
)

/** One selectable canonical species for manual mapping of a pending read. */
data class VpetSpeciesChoice(val canonicalId: String, val name: String, val level: String?)

/**
 * One imported partner that can be sent back to a V-Pet.
 *
 * Only partners imported from a decoded read that persisted a [VpetProfile] provenance sidecar
 * can be candidates, because the profile is the only trustworthy source for the device-side
 * fields a write frame needs. [displayName] is a display-only label (decoded name, or a
 * model/species-number fallback) and never replaces [profile].
 */
data class VpetWriteCandidate(
    val individualId: String,
    val displayName: String,
    val profile: VpetProfile,
)

/**
 * Result of importing one decoded read into Storage as an APP partner (PLAN.md D3).
 *
 * [InvalidRead] reports a payload integrity problem, which is distinct from [Failed]: an invalid
 * read never creates a partner or a mappable pending entry, so the user has to read the device
 * again instead of retrying the import.
 */
sealed class VpetImportOutcome {
    data class Imported(
        val individualId: String,
        val characterId: Long,
        val speciesName: String?,
    ) : VpetImportOutcome()

    data class Pending(val pending: VpetPendingRead) : VpetImportOutcome()

    /** The decoded payload is incomplete or failed its integrity check; nothing was persisted. */
    data class InvalidRead(val message: String) : VpetImportOutcome()

    data class Failed(val message: String) : VpetImportOutcome()
}

/**
 * V-Pet read ingestion for the transfer feature.
 *
 * Imports decoded reads as APP partners with `IMPORTED` origin (D3), keeps reads whose species
 * cannot be resolved (or that the participation gate blocks) as pending entries in a DataStore
 * list (D7), and never deduplicates reads (D4: every import creates a new individual).
 *
 * Domain boundary only: implementations own Room/DataStore access; this interface stays free of
 * Android and Room types.
 */
interface VpetRepository {
    val pendingReads: Flow<List<VpetPendingRead>>

    suspend fun import(snapshot: VpetReadSnapshot): VpetImportOutcome

    suspend fun mapPending(id: String, canonicalId: String): VpetImportOutcome

    suspend fun discardPending(id: String)

    suspend fun searchSpecies(query: String, limit: Int = 20): List<VpetSpeciesChoice>

    /**
     * Provenance profile persisted atomically with an imported partner, or null when the
     * individual was not imported from a V-Pet read (or predates profile persistence).
     */
    suspend fun profile(individualId: String): VpetProfile?

    /**
     * Imported partners that can be transferred back to a V-Pet, newest read first.
     *
     * Only individuals with `IMPORTED` origin that also have a persisted [VpetProfile] appear
     * here: without provenance there is no trustworthy source for the fields a write frame needs.
     */
    suspend fun writeCandidates(): List<VpetWriteCandidate>
}
