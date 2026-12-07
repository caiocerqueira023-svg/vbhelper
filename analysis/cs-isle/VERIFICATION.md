# Verification — CS DigiFarm islands debug placeholder (T5, final round 3)

Date: 2026-12-06 (owner review rounds: painted-plate rejection → 3D model → texture/hole
fixes). Host: Windows, JDK 25 (Temurin), Gradle 9.6.1 via the project wrapper,
Android SDK at `C:\Users\julye\AppData\Local\Android\Sdk`. Commands run from the
repository root.

## What was extracted (evidence)

| item | evidence |
|---|---|
| The five Cyber Sleuth DigiFarm islands are five separate 3D field models: `t3002f` (island 1) … `t3006f` (island 5), field `t30` subareas 2..6 | `analysis/cs-sleuth/extract/DSDB/field_area_para` (unpacked: field 18 = `t30`, `map_model` = `t3001`..`t3006`); `analysis/cs-isle/mbe_tmp/field_area/field_area_para.mbe/018_t30.csv` |
| Field decode: 22-36 meshes, 7-8 materials, 6 textures per model (`geom/.skel/.name`) | `analysis/cs-isle/geom/parse_dscs_model.py` (Phecrakki Blender-Tools-for-DSCS reader port) |
| Textures: `t300N_tex1` (terrain atlas, 1024²), `t300N_obj1` (props atlas, 512²), `t300N_lgt1` (baked lightmap, sampled with UV2), shared `t3002_env`/`clo1`/`nil` | manifest `provenance` (DDS SHA-256s + used-by flags); `uvs`/`lightmap` decisions |
| Exactly five islands ship; save layout `farm[5][10]` | `rea/REA_FINDINGS.md`; `analysis/cs-sleuth/SPEC.md` §9 |
| `resources/media/M100..M104.mvgl` are DSCS-encrypted fonts, not island data | `rea/REA_FINDINGS.md`, `rea/mvgl_media_probe.md` |
| The painted `digifarm_top01..05` plates are the farms' overview/backdrop art, not the island mesh | `geom/GEOM_FORMAT.md`; superseded as the runtime asset |

## Runtime pipeline (correctness-first)

- Original per-material textures are embedded (no merged/renamed atlas): terrain
  `t300N_tex1` + props `t300N_obj1`; material → texture from `ColorSampler`.
- Raw engine diffuse UV channel (`UV`) is passed straight through to glTF UVs; no
  V flip. Orientation is proven by the upright Japanese sign text in
  `preview/cs_island_01_closeup_props.png`.
- Alpha is decided **per primitive** by sampling the real texture alpha at interior
  barycentric points of each triangle (vertex-only sampling hit UV-island seams in
  transparent atlas gaps and wrongly punched holes through the lawn): opaque
  terrain/props → OPAQUE; binary decals → MASK; soft effect meshes → BLEND.
- All materials `doubleSided: true`: the voxel shells/cliffs and the island
  underside are seen from both sides; backface culling read as holes.
- Shared >150-CU background layers (sky dome, void planes, cloud rings) and the
  `nil`/`clo1`/`env` material sets are excluded.
- Scale: per-island uniform `s = 1.8 / max(size_x, size_z)` CS units; central
  plateau centred on app origin and shifted so the walkable ground reads y≈0.
  Root node `Island` (identity TRS), so the viewport's ±0.012 bob binds.
- **Not baked in this build:** the game's baked lightmap (`t300N_lgt1`, sampled
  with `UV2`) and per-vertex colours (`COLOR_0`). glTF has no second multiply
  texture; the earlier texture-space merge was the "broken/out-of-place" pipeline
  and was removed. The manifest records the correct future recipe (new unwrap +
  EMIT bake of diffuse(UV) × lightmap(UV2) × vertex-colour).

## Asset checks (automated)

`python analysis/cs-isle/verify_assets.py` → **exit 0**. It validates valid glTF 2.0
containers, single root node `Island`, embedded PNGs only, unlit/emissive-baked
materials, `doubleSided` on every material, no lights, valid alpha modes,
POSITION+TEXCOORD_0+indices on every primitive, and cross-checks every manifest
`glbSha256` against the shipped bytes.

| asset | source | bytes | materials | embedded textures |
|---|---|---|---|---|
| cs_island_01.glb | t3002f | 1,928,260 | obj1_opaque, tex1_mask, tex1_opaque | 512² props + 1024² terrain |
| cs_island_02.glb | t3003f | 1,872,356 | obj1_opaque, tex1_mask, tex1_opaque | 512² + 1024² |
| cs_island_03.glb | t3004f | 2,228,084 | tex1_mask, tex1_opaque, obj1_opaque | 512² + 1024² |
| cs_island_04.glb | t3005f | 2,718,220 | obj1_opaque, tex1_mask, tex1_opaque | 512² + 1024² |
| cs_island_05.glb | t3006f | 2,920,916 | obj1_opaque, tex1_mask, tex1_opaque | 512² + 1024² |

Total 11.13 MiB. SHA-256 values are in `app/src/main/assets/digifarm/cs_islands/manifest.json`
and the mirror `analysis/cs-isle/manifest.json` (47,383 B). The APK packaging check
compares every packaged entry hash against the source files after
`assembleDebug` (see below).

## Build / test results

| gate | command | result |
|---|---|---|
| Kotlin compile (debug) | `.\gradlew.bat :app:compileDebugKotlin --console=plain --no-build-cache` | **BUILD SUCCESSFUL** |
| Unit tests (feature) | `.\gradlew.bat :app:testIntegrityCheckUnitTest --tests "com.tamerslab.settings.data.DebugSettingsRepositoryTest" --console=plain --no-build-cache` | **BUILD SUCCESSFUL**, 8 tests / 0 failures |
| Unit tests (rendering + theme recolor) | `.\gradlew.bat :app:testIntegrityCheckUnitTest --tests "com.tamerslab.rendering.*" --console=plain --no-build-cache` | **BUILD SUCCESSFUL**, 56 tests / 0 failures (incl. 16 `CsIslandThemeRecolorTest`) |
| Debug APK | `.\gradlew.bat :app:assembleDebug --console=plain --no-build-cache` | **BUILD SUCCESSFUL** (round 5: 12m07s; round 6: 4m49s with `--no-daemon "-Dorg.gradle.jvmargs=-Xmx5120m ..." "-Dorg.gradle.project.kotlin.compiler.execution.strategy=in-process"` after the shared Kotlin daemon OOMed on a 15 GB box), `app/build/outputs/apk/debug/app-debug.apk` **281,754,323 B** (round 6); ZIP check: exactly the 5 GLBs + manifest, every entry SHA-256-identical to source, no `_build`/`cs_farm` strays |
| Lint | `.\gradlew.bat :app:lint` | feature strings clean (translated in `values`, `values-pt-rBR`, `values-ja`); only the 9 pre-existing `transfer_mod_species_*` Japanese-missing errors from commit `1e0660f9` remain (unrelated, untouched) |

(The project has no `:app:testDebugUnitTest` task; unit tests run under the
`integrityCheck` variant. Kotlin is unchanged since the last successful run; only
the island assets changed in the final round.)

## Debug gating (code audit)

* `DebugSettingsRepository` only exposes a placeholder GLB when
  `enabled && farmIsland != DEFAULT`; with Debug off the selection resets to
  `DEFAULT` and the stored preference is deleted.
* `FarmHomeWorld` passes `debugSettings.farmIslandAsset ?: Digifarm3dMap.runtimeAsset`
  to the existing `Digifarm3dViewport`, which hot-swaps through `switchAsset`.
  On load failure it reverts to `DEFAULT` and keeps the existing error surface.
* Picker UI is rendered only from Debug-gated call sites (Settings → Debug →
  "Farm island (debug)"; Farm home menu → "Farm island (debug)").
* Unit tests cover: shipped-island default, fail-closed when Debug is off, the five
  asset paths, restart persistence, reset on Debug revoke, unknown preference
  fallback.

## Visual acceptance (owner review round 3)

- Textures are now aligned and in place: `preview/cs_island_01_closeup_ground.png`
  (rails/flowers/paths on the lawn), `cs_island_01_closeup_props.png` (palms,
  fences, upright sign), `cs_island_01_side.png` (no culling holes).
- The pure-black quads that remained along raised edges are the game's additive
  `OverlayColorSampler` effect meshes (OverlayStrength 1.0, `t300N_tex1`); glTF has
  no additive blend, so their black atlas regions appear dark. Excluding them was
  tested and made the island worse (they cover real gaps between grass/path
  shells → large holes), so they are kept alpha-masked. Documented in the manifest
  (`decisions.effectOverlays`) and `preview.md`.
- The remaining dark lawn tiles are authored dark grass/shadow/water tiles in
  `t300N_tex1`; the in-game reference lawn shows the same patches (not misplaced
  shading). `preview/cs_farm_compare.md` records the comparison.

## Not verified (explicit)

* **On-device visual verification was not performed.** The connected physical
  device (`SM-A346M`, Android 15) was left untouched; the only configured AVD
  (`tamers`) references an Android 37.1 system image whose files are absent, so
  the emulator cannot boot without a multi-GB download.
  Manual check: `adb install -r app/build/outputs/apk/debug/app-debug.apk`,
  Settings → Debug → enable, then Settings → Debug → "Farm island (debug)" (or
  farm home menu) → pick `Cyber Sleuth island 1..5`.
* Limitations (documented in `preview/preview.md` / manifest):
  * No baked lightmap/vertex-colour shading — the runtime is diffuse-only flat
    unlit (the game multiplies by `t300N_lgt1` via UV2 and vertex grey shading;
    the correct bake recipe is recorded for a future iteration).
  * A few small black quads remain in extreme close-ups from the additive effect
    overlays (approximated as alpha-masked).
  * No sky/cloud/void background layers; the app's dark background shows instead.
  * Islands 04/05 fill the lower frame and can run under the farm HUD (as the
    shipped cliff does); the app also forces `emissiveFactor` 1.45 on the first
    primitive (expected, same as shipped).

## Owner review round 4 — app fit, bob, scale and theme colors

Requested: (1) the island must follow the shipped Links island's gentle up/down
bob, (2) the island reads too small next to the Links island / Cyber Sleuth
proportions, (3) the whole island must recolor with the app theme like the Links
island (using the original textures recolored), including the Linkz-style bottom
fade on the sides.

Implemented:

* **Bob**: `Digifarm3dViewport` now binds the bob via `bindIslandBob(asset)` (node
  `Island`, with an asset-root fallback for the placeholder), logs
  `Island bob bound to … (bobScale=…)`, and scales the amplitude with the island
  width for the placeholder assets (`bobScaleFor`, shipped amplitude 0.012
  unchanged; placeholder ≈ 2.4/1.9 × 0.012 ≈ 0.0152). The shipped asset path is
  unchanged (`bobScale = 1`).
* **Scale/placement**: all five GLBs rebuilt at per-island uniform scale
  `s = 2.4 / max(size_x, size_z)` CS units (was 1.8) and re-centred on the
  collision walkable floor (`t300Nc.geom` mesh0 bounds centre, floor at y≈0).
  The app resident proxy height is 0.091 world units; previews
  `preview/cs_island_0N_proxies.png` + `digi_farm_3d_shipped_proxies.png` show the
  new proportion against the shipped island.
* **Bottom fade**: cliff/underside faces (world y < 0) are split from the opaque
  primitives into `*_tex1_fade` / `*_obj1_fade` BLEND primitives. Their blending
  alpha comes from a shared 4×256 vertical-gradient PNG bound as
  `baseColorTexture` on **TEXCOORD_1** (guaranteed glTF alpha; the earlier
  COLOR_0-vertex-alpha idea was dropped), while the emissive texture stays on
  TEXCOORD_0.
* **Theme recolor**: debug-only `rendering/CsIslandThemeRecolor.kt` parses each
  placeholder GLB's embedded emissive PNGs, recolors them per `AppTheme` with the
  v5 recipe — only the island's **dominant hue family** (grass/turf) moves onto
  the theme hue: per-image dominant hue, hue-band weight (full shift within 0.08
  turn, fading to none at 0.22), `newHue = mix(hue, themeHue + shortestDelta*0.25,
  weight)`, `S' = S*0.97`, `V' = V*0.97`, alpha byte-exact — so decorations
  (flowers, fences, paths, water) and the actual white/grey stone keep their
  authored colours; `emissiveFactor` 1.0 dark / 0.94 light. It binds
  `emissiveMap` + `emissiveFactor` only, is deferred until gltfio finishes
  loading, cancels stale generations, and fails safe. The shipped asset path is
  untouched. Offline previews:
  `preview/cs_island_01_theme_{vb_helper,vb_lab,vb_arena,digimon_net}.png` and
  `preview/cs_island_theme_montage.png` (rendered by
  `tools/digifarm/cs_farm/theme_recolor.py` + `render_previews.py`, exact recipe
  parity with the Kotlin core).

Verification for this round:

* `python analysis/cs-isle/verify_assets.py` → **exit 0** (it now also enforces
  the fade contract: `*_fade` materials are BLEND with a TEXCOORD_1 gradient
  `baseColorTexture`, and fade primitives carry TEXCOORD_1).
* `:app:compileDebugKotlin` → **BUILD SUCCESSFUL**;
  `:app:testIntegrityCheckUnitTest --tests "com.tamerslab.rendering.*"` →
  **BUILD SUCCESSFUL**, 56 tests / 0 failures (the 16 `CsIslandThemeRecolorTest`
  tests cover the v5 hue-band recolor core + GLB parser).
* Debug APK rebuilt: **BUILD SUCCESSFUL**, 281,594,741 B; the APK contains
  exactly the five GLBs + manifest (hash-identical) and both new Kotlin files
  compile into it.
* No on-device visual verification (same environment limitation as before); the
  offline previews use the exact app home camera and the app's resident height.

## Owner review round 5 — device regression (spikes, holes, gradient, FPS)

Owner report after installing round 4: "model appears to be broken with spikes
protruding, there are more holes apparently, you didn't really understood the
gradient, and mainly the performance of the app just has gone to hell."

Root causes found and fixed:

1. **Spikes / holes (asset corruption)** — `cs_island_05.glb` wrote a primitive
   with 87,966 vertices but UNSIGNED_SHORT indices, so indices above 65,535
   wrapped: random giant triangles (spikes), missing geometry (holes) and heavy
   GPU overdraw (the FPS collapse the owner saw). The builder now dedupes
   vertices per primitive and asserts no 16-bit overflow, valid index range and
   no triangle edge > 0.3 world units. Worst edge is now 0.153 (was 1.38).
   `analysis/cs-isle/verify_assets.py` enforces these checks (it also validates
   accessor/index widths and edge lengths now), so this class of bug cannot ship
   again silently.
2. **Gradient semantics** — the previous design *removed* the opaque faces below
   y=0 and replaced them with BLEND faces, so the whole underside became
   see-through (the "holes"). The Links island instead keeps opaque geometry and
   fades into the backdrop only near its bottom rim. New design: base primitives
   keep **all** faces opaque; a small **bottom-band overlay** (lowest ~35 % of
   the island height, 4.8–14.3 % of the base index count) draws the fade:
   gradient alpha from the shared 4×256 PNG on TEXCOORD_1 and emissive =
   white × `emissiveFactor`; at runtime `CsIslandThemeRecolor` sets that factor
   to the **linearized** theme background (`Colors.toLinear`, the same path the
   viewport sky uses) so the bottom blends exactly into the void.
3. **Performance** — besides the index corruption: vertices are deduplicated
   (island 05 props 87,966 → 34,836) and fade overlays share the base POSITION
   accessors, so the shipped GLBs went from 14.16 MiB to **8.59 MiB** and the BLEND
   draw is a small bottom band instead of the old full-shell fade. On the Kotlin
   side, `CsIslandThemeRecolor` now caches the parsed GLB and the decoded source
   bitmaps so a theme switch only re-runs the pixel recolor (no PNG decode/parse),
   never recolors `*_fade` materials, and does zero per-frame work (`onFrame` is a
   field write + null check). Logs: `Prepared <theme>: decoded=N (cached=M), …`.

Verified: `verify_assets.py` → **exit 0** on all five rebuilt GLBs; assets are
1,455,212–2,216,012 B each; previews re-rendered including island 05 side/below;
theme previews regenerated with the v5 recipe and the overlay fade. APK rebuilt
and ZIP-checked against the source files (hashes in the table below).

## Removal

See `analysis/cs-isle/REMOVAL.md` for the complete file/string/test checklist.
