package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.CyberSleuthGameData
import com.tamerslab.gamesave.CyberSleuthSaveReader
import com.tamerslab.species.CanonicalSpeciesCatalog
import com.tamerslab.species.CanonicalSpeciesDto

/**
 * The Cyber Sleuth Complete Edition species names shipped with the save-editor research table.
 * It only resolves display/canonical names; ids are sparse and modded ids stay unresolved, never
 * guessed. Creation never depends on this table for stats.
 */
class CyberSleuthSpeciesTable private constructor() : NdsStorySpeciesSource {
    override val gameId: String = CyberSleuthSaveReader.GAME_ID
    override val formatProfile: String = CyberSleuthSaveReader.PROFILE
    override val codecVersion: Int = CyberSleuthSaveReader.CODEC_VERSION
    private var mapCatalog: CanonicalSpeciesCatalog? = null
    private var canonicalToNative: Map<String, Long> = emptyMap()

    override fun name(speciesId: Long): String? =
        CyberSleuthGameData.name(speciesId) ?: CyberSleuthGameData.modName(speciesId)

    override fun lineage(speciesId: Long): List<Long> = emptyList()

    fun isKnown(speciesId: Long): Boolean =
        CyberSleuthGameData.isKnownSpecies(speciesId) || CyberSleuthGameData.loadModSpecies().containsKey(speciesId)

    fun canonicalId(speciesId: Long, catalog: CanonicalSpeciesCatalog): String? {
        val name = name(speciesId) ?: return null
        return SpeciesNameResolver.resolve(catalog, name)?.id
    }

    fun nativeId(species: CanonicalSpeciesDto, catalog: CanonicalSpeciesCatalog): Long? {
        val map = mapping(catalog)
        map[species.id]?.let { return it }
        return SpeciesNameResolver.resolve(catalog, species.name)?.let { map[it.id] }
    }

    @Synchronized
    private fun mapping(catalog: CanonicalSpeciesCatalog): Map<String, Long> {
        if (mapCatalog === catalog) return canonicalToNative
        val built = LinkedHashMap<String, Long>()
        for ((id, name) in CyberSleuthGameData.load().species) {
            val canonical = SpeciesNameResolver.resolve(catalog, name) ?: continue
            val existing = built[canonical.id]
            if (existing == null || id < existing) built[canonical.id] = id
        }
        // Ids added by the bundled UltimateDigimonPack table are only a fallback: a retail id always
        // wins, and a name the catalog cannot resolve stays available through name()/modName().
        for ((id, name) in CyberSleuthGameData.loadModSpecies()) {
            val canonical = SpeciesNameResolver.resolve(catalog, name) ?: continue
            if (built[canonical.id] == null) built[canonical.id] = id
        }
        mapCatalog = catalog
        canonicalToNative = built
        return built
    }

    companion object {
        @Volatile private var cached: CyberSleuthSpeciesTable? = null

        fun load(): CyberSleuthSpeciesTable = cached ?: synchronized(this) {
            cached ?: CyberSleuthSpeciesTable().also { cached = it }
        }
    }
}

