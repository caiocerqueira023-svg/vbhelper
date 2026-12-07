package com.tamerslab.transfer.data.gameSave

import com.tamerslab.species.CanonicalSpeciesCatalog
import com.tamerslab.species.CanonicalSpeciesDto
import java.text.Normalizer
import java.util.Locale

/**
 * Resolves the names used by the game tables and by the saves themselves onto the bundled catalog.
 *
 * The catalog's own [CanonicalSpeciesCatalog.resolve] is exact. Game data uses many short forms
 * that the catalog does not alias ("Rosemon BM", "Volcanomon", "Agumon (Blk)"), and a modded save
 * only has the record's stored name. This resolver tries the exact lookup first, then explicit
 * game-name aliases and finally a conservative abbreviation expansion; it never returns an
 * arbitrary species when a name is ambiguous.
 */
object SpeciesNameResolver {
    /** Explicit alias keys are compact (letters/digits only) so punctuation and spacing do not matter. */
    private val aliases: Map<String, String> = buildMap {
        // Time Stranger short forms that are unique once expanded.
        put("lucemoncm", "digimon.lucemonfalldownmode")
        put("belphemonrm", "digimon.belphemonragemode")
        put("chronomonhm", "digimon.chronomonholymode")
        put("chronomondm", "digimon.chronomondestroymode")
        put("volcanomon", "digimon.volcamon")
        put("gallantmoncm", "digimon.gallantmonchaosmode")
        put("jupitermonwm", "digimon.jupitermonwrathmode")
        put("junomonhm", "digimon.junomonhystericmode")
        put("cerberusmonwm", "digimon.cerberumonwerewolfmode")
        put("megakabuterimon", "digimon.atlurkabuterimonred")
        put("metalgreymonblue", "digimon.metalgreymonvirus")
        put("imperialdramonfm", "digimon.imperialdramonfightermode")
        put("imperialdramonpm", "digimon.imperialdramonpaladinmode")
        put("imperialdramondm", "digimon.imperialdramondragonmode")
        put("lucemonsm", "digimon.lucemonsatanmode")
        put("belphemonsm", "digimon.belphemonsleepmode")
        put("omnimonmm", "digimon.omegamonmercifulmode")
        put("greatgrizzlymon", "digimon.greatgryzmon")
        put("magnagarurumondetached", "digimon.magnagarurumon")
        put("rapidmon", "digimon.rapidmonarmor")
        put("ultimatebrachiomon", "digimon.ultimatebrachimon")
        put("justimon", "digimon.justimonblitzarm")
        put("leopardmonlm", "digimon.duftmonleopardmode")
        put("bacchusmondm", "digimon.bacchusmon")
        put("cherubimonblack", "digimon.cherubimonvice")
        put("beelzemonbm", "digimon.beelzebumonblastmode")
        put("shinegreymonbm", "digimon.shinegreymonburstmode")
        put("miragegaogamonbm", "digimon.miragegaogamonburstmode")
        put("ravemonbm", "digimon.ravemonburstmode")
        put("rosemonbm", "digimon.rosemonburstmode")
        put("craniamonenbarrmon", "digimon.craniummonenbarrmon")
        // Cyber Sleuth names, including the Arcadiamon spelling and the Black short form.
        put("agumonblk", "digimon.agumonblack")
        put("agumonbk", "digimon.agumonblack")
        put("agumonyl", "digimon.agumon")
        put("agumontaichi", "digimon.agumon")
        put("agumonshibuya", "digimon.agumon")
        put("agumonunknown", "digimon.agumon")
        put("agumonbondofcourage", "digimon.agumonyukinokizuna")
        put("agumonbondofbravery", "digimon.agumonyukinokizuna")
        put("agumonbondofcourage2006", "digimon.agumonyukinokizuna")
        put("gabumonbondoffriendship", "digimon.gabumonyujonokizuna")
        put("arcadiamonintr", "digimon.arkadimonbaby")
        put("arcadiamonrookie", "digimon.arkadimonchild")
        put("arcadiamonchampion", "digimon.arkadimonadult")
        put("arcadiamonultimate", "digimon.arkadimonperfect")
        put("arcadiamonmega", "digimon.arkadimonultimate")
        put("arcadiamonultra", "digimon.arkadimonsuperultimate")
        put("gabumonblk", "digimon.gabumonblack")
        put("garurumonblk", "digimon.garurumonblack")
        put("weregarurumonblk", "digimon.weregarurumonblack")
        put("metalgabumonblk", "digimon.metalgarurumonblack")
        put("kerpymonblk", "digimon.cherubimonvice")
        put("sistermonbawake", "digimon.sistermonblancawake")
        put("sistermoncawake", "digimon.sistermoncielawake")
        put("chaosmonva", "digimon.chaosmonvaldurarm")
    }

    /** Conservative short-form expansions for names that are not in [aliases]. */
    private val expansions: List<Pair<Regex, String>> = listOf(
        Regex("\\bBM\\b") to "Burst Mode",
        Regex("\\bCM\\b") to "Chaos Mode",
        Regex("\\bRM\\b") to "Rage Mode",
        Regex("\\bSM\\b") to "Satan Mode",
        Regex("\\bWM\\b") to "Wrath Mode",
        Regex("\\bHM\\b") to "Hysteric Mode",
        Regex("\\bFM\\b") to "Fighter Mode",
        Regex("\\bPM\\b") to "Paladin Mode",
        Regex("\\bMM\\b") to "Merciful Mode",
        Regex("\\bLM\\b") to "Leopard Mode",
        Regex("\\bVA\\b") to "Valdur Arm",
        Regex("\\bDM\\b") to "Dragon Mode",
        Regex("\\bBlk\\b") to "Black",
        Regex("\\bBK\\b") to "Black",
        Regex("\\(DLC\\)") to "",
        Regex("\\(Giant\\)") to "",
        Regex("\\(Detached\\)") to "",
        // Cyber Sleuth ships five "NX" variants (Alphamon, Crusadermon, Gallantmon, Leopardmon,
        // Omnimon) that are the same Digimon as their base form; show the counterpart's artwork.
        Regex("\\bNX\\b") to "",
    )

    private val parenthetical: Regex = Regex("\\s*\\([^)]*\\)\\s*$")

    /**
     * @param rawName the name stored in a game table or in a save record.
     * @return the catalog species, or null when the name is unknown or ambiguous.
     */
    fun resolve(catalog: CanonicalSpeciesCatalog, rawName: String?): CanonicalSpeciesDto? {
        val raw = rawName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        catalog.resolve(raw)?.let { return it.takeIf { species -> species.kind == "DIGIMON" } }
        aliases[compact(raw)]?.let { id ->
            catalog.speciesById[id]?.takeIf { it.kind == "DIGIMON" }?.let { return it }
        }
        // "Rosemon: Burst Mode" and "Rosemon BM" differ only in punctuation/case for the catalog.
        catalog.resolve(raw.replace(':', ' '))?.let { return it.takeIf { species -> species.kind == "DIGIMON" } }
        for ((pattern, replacement) in expansions) {
            val expanded = pattern.replace(raw, replacement).replace(Regex("\\s+"), " ").trim()
            if (expanded != raw) {
                catalog.resolve(expanded)?.let { return it.takeIf { species -> species.kind == "DIGIMON" } }
                catalog.resolve(parenthetical.replace(expanded, "").trim())
                    ?.let { return it.takeIf { species -> species.kind == "DIGIMON" } }
            }
        }
        // Last resort: a plain base name whose parenthetical form is unique in the catalog.
        val base = parenthetical.replace(raw, "").trim()
        if (base != raw && base.isNotEmpty() && compact(base).length >= 4) {
            val hits = catalog.data.species.filter { it.kind == "DIGIMON" && compact(it.name) == compact(base) }
            if (hits.size == 1) return hits.single()
        }
        return null
    }

    /** The raw name to show when no catalog species exists (modded or unresolved names). */
    fun displayName(rawName: String?): String? = rawName?.trim()?.takeIf { it.isNotEmpty() }

    internal fun compact(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFKD)
        .lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
}
