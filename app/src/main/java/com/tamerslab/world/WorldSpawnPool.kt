package com.tamerslab.world

import com.tamerslab.data.database.AppDatabase
import com.tamerslab.domain.card.CardCharacter
import com.tamerslab.species.PlaceholderSprite
import com.tamerslab.species.SpeciesAppearanceRepository

/**
 * The only Digimon the World/Radar may materialize as wild encounters:
 *
 * - characters from the owner's enabled DiM/BEM cards that the app identified to a canonical species
 *   (unidentified custom cards never spawn), and
 * - catalog species whose presentable VB frames ship inside the app (owner does not need that DiM).
 *
 * Species with no usable artwork — and the neutral placeholder marker — stay out of the world. A
 * catalog species whose only shipped VB frames exist but whose database row is the placeholder is
 * still spawnable: its artwork comes from the bundled frames, so its id is reported as an exemption
 * for the placeholder filters.
 */
class WorldSpawnPool(
    private val db: AppDatabase,
    private val appearances: SpeciesAppearanceRepository?,
) {
    data class Selection(
        val characters: List<CardCharacter>,
        /** Spawnable ids whose stored sprite is the placeholder but whose VB frames ship in the app. */
        val placeholderExemptCharacterIds: Set<Long>,
    )

    suspend fun selection(): Selection {
        val appearances = appearances
        if (appearances == null) {
            // The filter needs the bundled catalog; direct DB fixtures keep the plain character pool.
            return Selection((db.characterDao().getCharactersForWorldSpawns() + db.characterDao().getCatalogDefinitions())
                .distinctBy { it.speciesId ?: it.id.toString() }
                .filter { it.spriteId != PlaceholderSprite.ID.toLong() }, emptySet())
        }
        val bakedSpecies = appearances.bundledVbSpeciesIds()
        val placeholder = PlaceholderSprite.ID.toLong()
        val identified = db.characterDao().getIdentifiedCharactersForWorldSpawns()
            .filter { it.spriteId != placeholder }
        val catalog = db.characterDao().getCatalogDefinitions()
            .filter { it.speciesId in bakedSpecies }
        val characters = (identified + catalog)
            .distinctBy { it.speciesId ?: it.id.toString() }
        val placeholderExempt = catalog
            .filter { it.spriteId == placeholder }
            .mapTo(mutableSetOf()) { it.id }
        return Selection(characters, placeholderExempt)
    }

    suspend fun characters(): List<CardCharacter> = selection().characters

    /** True when [cardCharacterId] belongs to the world encounter pool. */
    suspend fun allows(cardCharacterId: Long): Boolean = selection().characters.any { it.id == cardCharacterId }
}
