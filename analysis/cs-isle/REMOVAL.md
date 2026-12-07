# TEMPORARY — Cyber Sleuth DigiFarm island placeholder (removal checklist)

Added 2026-12-05 at the owner's request: the five Digimon Story: Cyber Sleuth
DigiFarm islands are selectable in the Tamers Lab farm home **in parallel with the
shipped Digimon Links island**, behind the master Debug switch only. The owner
explicitly framed this as *test content that will not be permanent*: a placeholder
until the real island decision/art exists.

The islands are the **actual 3D field models from the game**, not painted
stand-ins: DSDB `t3002f` … `t3006f` (field `t30` subareas 2..6) — island N is
`t300(1+N)f`. They were decoded with `analysis/cs-isle/geom/parse_dscs_model.py`
(the DSCS `.geom/.skel/.name` reader), rescaled to the farm-home world and baked
to self-contained GLBs. The game's `digifarm_top01..05` painted plates (used for
the DigiFarm island-overview/backdrop art, not the island mesh) were the first,
rejected iteration and are only kept as analysis evidence under
`analysis/cs-isle/source/` + `geom/`.

Nothing here is released content. The runtime art is derived from retail game
data that the owner supplied locally; it must not be redistributed. The whole
feature is fail-closed: with Debug off, the farm renders exactly the same
`digifarm/3d/digi_farm_3d.glb` as before.

## How it behaves

* Settings → Debug → **Farm island (debug)** (also reachable from the farm home
  debug menu) lists the shipped island plus the five Cyber Sleuth islands.
* Selection is persisted in `app_preferences` as `debug_farm_island`, but only
  while Debug is on. Turning Debug off resets the choice to the shipped island
  and drops the stored value.
* If a placeholder GLB is missing or fails to load, the farm falls back to the
  shipped island automatically (`FarmHomeWorld` reverts the debug selection and
  keeps the existing "3D asset unavailable" message path).

## Files that are temporary (delete all of these to remove the feature)

Runtime assets:

* `app/src/main/assets/digifarm/cs_islands/cs_island_01.glb` .. `_05.glb`
* `app/src/main/assets/digifarm/cs_islands/manifest.json`

Kotlin:

* `app/src/main/java/com/tamerslab/settings/data/DebugFarmIsland.kt`
  (whole file; also drop the `farmIsland`/`farmIslandAsset` members from
  `DebugSettings`, the read/write of `debug_farm_island` in
  `DebugSettingsRepository`, and `setFarmIsland`)
* `app/src/main/java/com/tamerslab/settings/ui/dialogs/DebugFarmIslandDialog.kt`
  (whole file)
* `app/src/main/java/com/tamerslab/rendering/CsIslandThemeRecolor.kt`
  (whole file — the debug-only runtime theme recolor / GLB texture parser /
  Filament texture owner; see the file header)
* `app/src/main/java/com/tamerslab/farm/ui/digifarm/FarmHomeWorld.kt`
  (the `sceneAsset`/`debugSettings` block and the `onAssetError` fallback)
* `app/src/main/java/com/tamerslab/farm/ui/digifarm/Digifarm3dViewport.kt`
  (the TEMPORARY-marked hunks: `import com.tamerslab.rendering.CsIslandThemeRecolor`,
  `csIslandThemeRecolor` field + `onFrame`/`setTheme`/`clear`/`release` calls, the
  `launchLoad` CS-prefix bind branch that skips `collectPulsingGlows`, the
  `islandBobScale`/`bobScaleFor`/`bindIslandBob` additions, `tmpIslandBox`, and the
  `CS_ISLAND_*` constants)
* `app/src/main/java/com/tamerslab/farm/ui/home/FarmHomeHud.kt`
  (`onOpenFarmIslandPicker` parameter + the debug menu entry)
* `app/src/main/java/com/tamerslab/farm/ui/home/FarmHomeScreen.kt`
  (`showFarmIslandPicker` state, pass-through, dialog)
* `app/src/main/java/com/tamerslab/settings/ui/SettingsScreen.kt`
  (`showFarmIslandDialog` state, debug `SettingsEntry`, dialog block, import)

Tests:

* `app/src/test/java/com/tamerslab/settings/data/DebugSettingsRepositoryTest.kt`
  (the four `TEMPORARY` island tests and the string read/write plumbing in the
  helper; the original tests stay)
* `app/src/test/java/com/tamerslab/rendering/CsIslandThemeRecolorTest.kt`
  (whole file — recolor recipe + GLB texture parser tests)

Strings (all three shipping locales):

* `settings_debug_farm_island_*` entries in
  `app/src/main/res/values/strings.xml`, `values-pt-rBR/strings.xml` and
  `values-ja/strings.xml` (marked with the TEMPORARY comment)

Authoring/evidence (keep only while researching; not packaged):

* `analysis/cs-isle/` (plan, findings, model decode, previews, manifests, this checklist)
* `tools/digifarm/cs_farm/` (deterministic GLB builder + preview renderer)

## Source provenance (why these are placeholders)

* 3D island fields: `analysis/cs-sleuth/extract/DSDB/t3002f…t3006f.{geom,skel,name,anim}`
  (plus `t300Nc` collision and `t300Ns` ground models, not exported), from
  `DSDB.steam.mvgl` unpacked with MVGLTools 2.2.0
  (`--game=dscs --mode=unpack-mvgl`; see `analysis/cs-sleuth/STATUS.md` §7).
* Textures: `DSDB/images/t300N_tex1.img` (terrain atlas), `t300N_obj1.img`
  (props atlas), `t300N_lgt1.img` (baked lightmap), shared `t3002_env`,
  `t3002_clo1`, `t3002_nil`; all DDS SHA-256s are recorded in the shipped
  `manifest.json` and the mirrored `analysis/cs-isle/manifest.json`.
* The save format has five islands (`farm[5][10]`, `analysis/cs-sleuth/SPEC.md`
  §9); `field_area_para` maps field `t30` subareas to `t3002…t3006`; the game
  text calls them "Farm Island" / "Add Islands" / "Farm Expansion".

The GLBs are decoded from the game bytes (geometry, UVs, material/texture pairings,
NOT the baked lightmap — the earlier merge was broken and was removed), rescaled to
the farm-home world (owner round 4: ≈2.4-unit footprint, centred on the collision
walkable floor with ground at y≈0) and normalized for the app's emissive camera.
Cliff/underside faces are split into `*_fade` BLEND primitives whose alpha comes from
a shared 4×256 gradient `baseColorTexture` on TEXCOORD_1 (vertical fade toward the
island bottom). The runtime `CsIslandThemeRecolor` recolors each material's embedded
emissive PNG per app theme (per-image histogram-stretched luminance ramp, see the
class docstring) — the original textures are only colorized, never replaced on disk.
They are not a reimplementation of the farm scene (no sky/cloud layers, no runtime
shaders, no baked lightmap).
