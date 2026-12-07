package com.tamerslab.transfer.data.gameSave

import com.tamerslab.species.CanonicalSpeciesCatalog

/**
 * Story-game tables use the 2006 anime forms for Falcomon and Yatagaramon, and Time Stranger also
 * publishes the two Last Kizuna forms. Several table names are ambiguous in the global catalog
 * ("Falcomon" exists in both forms, "Yatakaramon" aliases both), so resolve them by native species
 * family first and only then fall back to the ordinary name lookup.
 */
internal object StorySpeciesForms {
    const val AGUMON_BOND = "digimon.agumonyukinokizuna"
    const val GABUMON_BOND = "digimon.gabumonyujonokizuna"
    const val FALCOMON_2006 = "digimon.falcomon2006"
    const val YATAGARAMON_2006 = "digimon.yatagaramon2006"

    /** Explicit native id overrides used by the shipped story tables. */
    fun overrideId(speciesId: Long): String? = when (speciesId) {
        489L, 840L -> AGUMON_BOND
        490L, 841L -> GABUMON_BOND
        else -> null
    }

    fun overrideName(rawName: String?): String? {
        val compact = rawName?.let(SpeciesNameResolver::compact) ?: return null
        return when {
            compact == "falcomon" || compact == "falcomon2006" -> FALCOMON_2006
            compact == "yatakaramon" || compact == "yatagaramon" || compact == "yatagaramon2006" ->
                YATAGARAMON_2006
            compact.contains("agumonbondofcourage") || compact.contains("agumonbondofbravery") ||
                compact.contains("agumonyukinokizuna") -> AGUMON_BOND
            compact.contains("gabumonbondoffriendship") || compact.contains("gabumonyujonokizuna") ->
                GABUMON_BOND
            else -> null
        }
    }

    fun canonicalId(catalog: CanonicalSpeciesCatalog, rawName: String?, speciesId: Long): String? =
        overrideId(speciesId) ?: overrideName(rawName)
            ?: SpeciesNameResolver.resolve(catalog, rawName)?.id
}
