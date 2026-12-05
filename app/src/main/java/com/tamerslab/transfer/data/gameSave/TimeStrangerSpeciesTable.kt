package com.tamerslab.transfer.data.gameSave

import com.tamerslab.gamesave.TimeStrangerGameData
import com.tamerslab.species.CanonicalSpeciesCatalog
import com.tamerslab.species.CanonicalSpeciesDto

/**
 * The game's own species table (shipped datamine) mapped onto the app's canonical species.
 * Names are resolved through the canonical catalog; ids are never assumed contiguous, so modded or
 * DLC species stay unresolved instead of being guessed.
 */
class TimeStrangerSpeciesTable private constructor(private val data: TimeStrangerGameData) : NdsStorySpeciesSource {
    override val gameId: String = com.tamerslab.gamesave.TimeStrangerSaveReader.GAME_ID
    override val formatProfile: String = com.tamerslab.gamesave.TimeStrangerSaveReader.PROFILE
    override val codecVersion: Int = com.tamerslab.gamesave.TimeStrangerSaveReader.CODEC_VERSION
    private var mapCatalog: CanonicalSpeciesCatalog? = null
    private var canonicalToNative: Map<String, Long> = emptyMap()

    override fun name(speciesId: Long): String? = data.name(speciesId)

    override fun lineage(speciesId: Long): List<Long> = emptyList()

    fun isKnown(id: Long): Boolean = data.isKnownSpecies(id)

    fun canonicalId(id: Long, catalog: CanonicalSpeciesCatalog): String? {
        val name = data.name(id) ?: return null
        return SpeciesNameResolver.resolve(catalog, name)?.id
    }

    /** Native species id for a canonical species, or null when this title cannot name it. */
    fun nativeId(species: CanonicalSpeciesDto, catalog: CanonicalSpeciesCatalog): Long? {
        val map = mapping(catalog)
        map[species.id]?.let { return it }
        return SpeciesNameResolver.resolve(catalog, species.name)?.let { map[it.id] }
    }

    @Synchronized
    private fun mapping(catalog: CanonicalSpeciesCatalog): Map<String, Long> {
        if (mapCatalog === catalog) return canonicalToNative
        val built = LinkedHashMap<String, Long>()
        for (row in data.speciesList()) {
            val canonical = SpeciesNameResolver.resolve(catalog, row.name) ?: continue
            val existing = built[canonical.id]
            if (existing == null || row.id < existing) built[canonical.id] = row.id
        }
        mapCatalog = catalog
        canonicalToNative = built
        return built
    }

    fun createdStats(speciesId: Long, level: Int): IntArray? = data.createdStats(speciesId, level)

    fun personalityName(id: Int): String? = data.personalities[id]

    /** Display stats in the game's own order: hp, sp, atk, def, int, spi, spd. */
    fun baseStats(speciesId: Long): IntArray? = data.baseStats(speciesId)

    companion object {
        @Volatile private var cached: TimeStrangerSpeciesTable? = null

        fun load(): TimeStrangerSpeciesTable = cached ?: synchronized(this) {
            cached ?: TimeStrangerSpeciesTable(TimeStrangerGameData.load()).also { cached = it }
        }
    }
}
