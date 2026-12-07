package com.tamerslab.transfer.data.gameSave

import android.content.Context
import com.tamerslab.species.CanonicalSpeciesCatalog

/**
 * Every registered game's own species tables, resolved by the observation's
 * (gameId, formatProfile, codecVersion) triple. One registry instead of a World DS-only table, so
 * NDS Story titles and the PC/console Story titles reuse the same identification code path.
 */
class NdsStorySpeciesTables(
    val ds1: WorldDsSpeciesTable,
    val ds2: Ds2SpeciesTable,
    val le: LeSpeciesTable,
    val ts: TimeStrangerSpeciesTable? = null,
    val cs: CyberSleuthSpeciesTable? = null,
) {
    fun resolve(gameId: String, formatProfile: String, codecVersion: Int): NdsStorySpeciesSource? =
        (listOfNotNull(ds1, ds2, le, ts, cs)).firstOrNull {
            it.gameId == gameId && it.formatProfile == formatProfile && it.codecVersion == codecVersion
        }

    fun name(gameId: String, formatProfile: String, codecVersion: Int, speciesId: Long): String? =
        resolve(gameId, formatProfile, codecVersion)?.name(speciesId)

    /**
     * The bundled canonical species for one game id. Dawn/Dusk and Lost Evolution answer from their
     * own full name tables; Time Stranger resolves through the canonical catalog; World DS answers
     * from its own name table.
     */
    fun canonicalId(gameId: String, formatProfile: String, codecVersion: Int, speciesId: Long,
        catalog: CanonicalSpeciesCatalog): String? {
        val table = resolve(gameId, formatProfile, codecVersion) ?: return null
        // Story tables use the 2006 Falcomon/Yatagaramon designs and Time Stranger's Bond forms;
        // resolve those by the game's native id before the globally ambiguous display name.
        StorySpeciesForms.overrideId(speciesId)?.let { return it }
        StorySpeciesForms.overrideName(table.name(speciesId))?.let { return it }
        if (table is Ds2SpeciesTable) return table.canonicalId(speciesId, catalog)
        if (table is LeSpeciesTable) return table.canonicalId(speciesId, catalog)
        if (table is TimeStrangerSpeciesTable) return table.canonicalId(speciesId, catalog)
        if (table is CyberSleuthSpeciesTable) return table.canonicalId(speciesId, catalog)
        val species = SpeciesNameResolver.resolve(catalog, table.name(speciesId)) ?: return null
        return species.id.takeIf { _ -> species.kind == "DIGIMON" }
    }

    fun lineage(gameId: String, formatProfile: String, codecVersion: Int, speciesId: Long): List<Long> =
        resolve(gameId, formatProfile, codecVersion)?.lineage(speciesId).orEmpty()

    companion object {
        @Volatile private var cached: NdsStorySpeciesTables? = null

        fun load(context: Context): NdsStorySpeciesTables = cached ?: synchronized(this) {
            cached ?: NdsStorySpeciesTables(WorldDsSpeciesTable.load(context), Ds2SpeciesTable.load(context),
                LeSpeciesTable.load(context), TimeStrangerSpeciesTable.load(), CyberSleuthSpeciesTable.load())
                .also { cached = it }
        }
    }
}
