package com.tamerslab.gamesave

/** Kept as the historic NDS name; every pending edit is a [NativeSavePendingEdit]. */
typealias NdsStoryPendingEdit = NativeSavePendingEdit

/**
 * NDS Story per-layout native editor seam. Writer repositories resolve one through
 * [NdsStorySaveEditors] (or the format-neutral [NativeSaveEditors]) instead of hardcoding a game
 * id, so a second layout can never reach the World DS byte windows by accident.
 * [Ds1SaveEditor] wraps the audited World DS implementation unchanged.
 */
interface NdsStorySaveEditor : NativeSaveEditor {
    val profile: NdsStoryProfile

    override val gameId: String get() = profile.gameId
    override val formatProfile: String get() = profile.formatProfile
    override val codecVersion: Int get() = profile.codecVersion
    override val partyVisibleCap: Int get() = profile.partyVisibleCap

    override fun supportsContainer(container: SaveContainer): Boolean =
        container == SaveContainer.PARTY || container == SaveContainer.BANK

    /** Every parsed NDS Story record is detachable: the editors clear all identity references. */
    override fun supportsRemoval(record: ObservedDigimon): Boolean = record.nativeIdentity != null

    override fun read(bytes: ByteArray): SaveObservation
    override fun removeRecord(source: ByteArray, observedRevision: String, recordKey: String): NdsStoryPendingEdit
    /** [container] selects the native destination (party/bank/farm); null keeps the layout default. */
    override fun insertRetained(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?): NdsStoryPendingEdit
    override fun insertGenerated(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?): NdsStoryPendingEdit
    override fun replaceRetained(destination: ByteArray, observedRevision: String, recordBase64: String): NdsStoryPendingEdit
    override fun admitToParty(source: ByteArray, observedRevision: String, recordKey: String): NdsStoryPendingEdit
    override fun restore(candidate: ByteArray, edit: NdsStoryPendingEdit): ByteArray
}

/** Resolves the audited editor for one layout. A layout without a verified editor returns null. */
object NdsStorySaveEditors {
    val all: List<NdsStorySaveEditor> = listOf(Ds1SaveEditor, Ds2SaveEditor, LostEvolutionSaveEditor)

    fun forProfile(profile: NdsStoryProfile): NdsStorySaveEditor? =
        all.firstOrNull { it.profile.gameId == profile.gameId && it.profile.formatProfile == profile.formatProfile &&
            it.profile.codecVersion == profile.codecVersion }

    fun forObservation(observation: SaveObservation): NdsStorySaveEditor? =
        NdsStoryProfiles.forObservation(observation)?.let(::forProfile)
}

/** World DS editor facade over the audited [WorldDsPartyEdits] byte windows. */
object Ds1SaveEditor : NdsStorySaveEditor {
    override val profile: NdsStoryProfile get() = NdsStoryProfiles.WORLD_DS

    override fun read(bytes: ByteArray): SaveObservation = WorldDsSaveReader().read(bytes)

    override fun removeRecord(source: ByteArray, observedRevision: String, recordKey: String): NdsStoryPendingEdit =
        WorldDsPartyEdits.removeForResearch(source, observedRevision, recordKey)

    override fun insertRetained(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?): NdsStoryPendingEdit =
        WorldDsPartyEdits.insertRetainedRecord(destination, observedRevision, recordBase64, container)

    override fun insertGenerated(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?): NdsStoryPendingEdit =
        WorldDsPartyEdits.insertGeneratedRecord(destination, observedRevision, recordBase64, container)

    override fun replaceRetained(destination: ByteArray, observedRevision: String, recordBase64: String): NdsStoryPendingEdit =
        WorldDsPartyEdits.replaceRetainedRecord(destination, observedRevision, recordBase64)

    override fun admitToParty(source: ByteArray, observedRevision: String, recordKey: String): NdsStoryPendingEdit =
        WorldDsPartyEdits.admitStorageRecordToParty(source, observedRevision, recordKey)

    override fun restore(candidate: ByteArray, edit: NdsStoryPendingEdit): ByteArray = when (edit) {
        is WorldDsResearchRemoval -> WorldDsPartyEdits.restoreResearchRemoval(candidate, edit)
        is WorldDsResearchInsertion -> WorldDsPartyEdits.restoreResearchInsertion(candidate, edit)
        is WorldDsResearchReplacement -> WorldDsPartyEdits.restoreResearchReplacement(candidate, edit)
        is WorldDsResearchAdmission -> WorldDsPartyEdits.restoreResearchAdmission(candidate, edit)
        else -> throw IllegalArgumentException("Edit does not belong to the World DS layout")
    }
}
