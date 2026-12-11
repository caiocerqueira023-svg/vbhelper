package com.tamerslab.species

/**
 * Forms the upstream species database does not ship as their own identity, but that the app must
 * still tell apart.
 *
 * Cyber Sleuth Complete Edition ships five "NX" variants (Alphamon, Omnimon, Gallantmon,
 * Crusadermon, Leopardmon) with their own save ids, stats and names. They are not the base Digimon,
 * so the app must never show them as that species, but they have no artwork of their own: each one
 * borrows its counterpart's Dot sets (and VB card slots) so the sprite is identical while the
 * identity, name and portrait entry stay the variant's own.
 *
 * The overlay is applied where the bundled catalog is built, is idempotent, and adds nothing when
 * the counterpart is missing or the form already exists in a newer catalog revision.
 */
internal object BundledSpeciesForms {
    private data class Variant(val id: String, val name: String, val counterpartId: String)

    private val variants = listOf(
        Variant("digimon.alphamonnx", "Alphamon NX", "digimon.alphamon"),
        Variant("digimon.omegamonnx", "Omnimon NX", "digimon.omegamon"),
        Variant("digimon.dukemonnx", "Gallantmon NX", "digimon.dukemon"),
        Variant("digimon.lordknightmonnx", "Crusadermon NX", "digimon.lordknightmon"),
        Variant("digimon.duftmonnx", "Leopardmon NX", "digimon.duftmon"),
    )

    fun augment(database: CanonicalSpeciesDatabaseDto): CanonicalSpeciesDatabaseDto {
        val byId = database.species.associateBy { it.id }
        val additions = variants.mapNotNull { variant ->
            if (variant.id in byId) return@mapNotNull null
            val counterpart = byId[variant.counterpartId] ?: return@mapNotNull null
            // Its own name and aliases only: copying the counterpart's aliases would make the base
            // name resolve ambiguously and would identify the variant as the base species again.
            counterpart.copy(id = variant.id, name = variant.name, aliases = listOf(variant.name))
        }
        if (additions.isEmpty()) return database
        return database.copy(species = database.species + additions)
    }
}
