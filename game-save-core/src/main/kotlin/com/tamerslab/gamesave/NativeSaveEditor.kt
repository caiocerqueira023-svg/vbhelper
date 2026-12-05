package com.tamerslab.gamesave

/**
 * One revision-bound candidate produced by a [NativeSaveEditor]. An editor never writes a file and
 * never mutates caller-owned bytes; a writer layer owns backups, journals and readback.
 */
interface NativeSavePendingEdit {
    val sourceRevision: String
    val candidateRevision: String
    val recordKey: String
    val candidateBytes: ByteArray

    /** Native identity the edit wrote or kept, when the edit defines one. */
    val nativeIdentity: String? get() = null
}

/**
 * Per-format native save editor. NDS Story layouts use [NdsStorySaveEditor]; PC/console Story
 * formats implement this directly through their own container codec. Resolve one through
 * [NativeSaveEditors] so a writer never hardcodes a game id.
 */
interface NativeSaveEditor {
    val gameId: String
    val formatProfile: String
    val codecVersion: Int

    /** Visible party slots the game allows an insert into. NDS profiles expose this per layout. */
    val partyVisibleCap: Int

    fun read(bytes: ByteArray): SaveObservation

    /** Containers an insertion may target for this layout. */
    fun supportsContainer(container: SaveContainer): Boolean

    /** True when the writer can detach this record from the save (it owns all its references). */
    fun supportsRemoval(record: ObservedDigimon): Boolean

    fun removeRecord(source: ByteArray, observedRevision: String, recordKey: String): NativeSavePendingEdit

    fun insertRetained(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer? = null): NativeSavePendingEdit

    fun insertGenerated(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer? = null): NativeSavePendingEdit

    /**
     * Optional story-block selector for formats that keep more than one story roster in one file
     * (Cyber Sleuth Complete Edition: 0 = Cyber Sleuth, 1 = Hacker's Memory). Formats with one
     * roster ignore it; editors that support it decide the block instead of their default heuristic.
     */
    fun supportsStorySelection(): Boolean = false

    fun insertRetained(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?, story: Int?): NativeSavePendingEdit =
        insertRetained(destination, observedRevision, recordBase64, container)

    fun insertGenerated(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?, story: Int?): NativeSavePendingEdit =
        insertGenerated(destination, observedRevision, recordBase64, container)

    /**
     * Formats that assign a fresh per-document identity on insertion can reserve ids already known
     * to the app archive (for example a stale binding left after restoring an older save), so a new
     * mapped Digimon is never written with an identity another archive row claims.
     */
    fun insertRetained(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?, story: Int?, identityFloor: Long): NativeSavePendingEdit =
        insertRetained(destination, observedRevision, recordBase64, container, story)

    fun insertGenerated(destination: ByteArray, observedRevision: String, recordBase64: String,
        container: SaveContainer?, story: Int?, identityFloor: Long): NativeSavePendingEdit =
        insertGenerated(destination, observedRevision, recordBase64, container, story)

    fun replaceRetained(destination: ByteArray, observedRevision: String, recordBase64: String): NativeSavePendingEdit

    /** Gives an existing storage record a visible party slot without changing its bytes. */
    fun admitToParty(source: ByteArray, observedRevision: String, recordKey: String): NativeSavePendingEdit

    fun restore(candidate: ByteArray, edit: NativeSavePendingEdit): ByteArray
}
