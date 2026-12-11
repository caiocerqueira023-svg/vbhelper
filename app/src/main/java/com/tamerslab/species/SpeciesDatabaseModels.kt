package com.tamerslab.species

data class SpeciesDatabaseDto(
    val version: Int = 0,
    /** DIM/BEM rosters: card dimId -> one-based character slot -> species. */
    val species: Map<String, Map<String, SpeciesEntryDto>> = emptyMap(),
    /** Species without a card-slot binding, keyed by a stable name slug. */
    val noDim: Map<String, SpeciesEntryDto> = emptyMap()
)

/** Card-bound entries first, then the general library. Callers de-duplicate by name. */
val SpeciesDatabaseDto.allEntries: Sequence<SpeciesEntryDto>
    get() = species.values.asSequence().flatMap { it.values.asSequence() } + noDim.values.asSequence()

data class SpeciesEntryDto(
    val name: String,
    val level: String? = null,
    val type: String? = null,
    val profile: String? = null,
    val specialMoves: List<String> = emptyList(),
    val sourceNotes: List<String>? = null,
    /** Stable catalog identity; card/slot coordinates are source bindings, not species IDs. */
    val speciesId: String? = null,
    val dotSprites: DotSpriteAssociationDto? = null
)

/** A short source dialogue set used as a style and interaction reference. */
data class SpeciesConversationExchange(
    val tamer: String = "",
    val digimon: String = ""
)

data class SpeciesConversationEntry(
    val characterId: String = "",
    val speciesName: String = "",
    val opening: String? = null,
    val exchanges: List<SpeciesConversationExchange> = emptyList(),
    val source: String? = null
)

data class SpeciesConversationDatabase(
    val version: Int = 1,
    val source: String = "",
    val entries: List<SpeciesConversationEntry> = emptyList()
)
