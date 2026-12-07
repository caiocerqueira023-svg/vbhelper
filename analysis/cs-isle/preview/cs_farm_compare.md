# CS DigiFarm island 1 vs. the in-game reference (round 4)

Reference: [`analysis/cs-isle/reference/in_game_digifarm_farm1.png`](../reference/in_game_digifarm_farm1.png)
("Farm Island 1 / Rank MAX"), compared with
[`cs_island_01.png`](cs_island_01.png) / [`cs_island_01_proxies.png`](cs_island_01_proxies.png)
(same farm-home camera as the app) and the shipped-island proxy baseline
[`digi_farm_3d_shipped_proxies.png`](digi_farm_3d_shipped_proxies.png).
Close-ups: [`cs_island_01_closeup_props.png`](cs_island_01_closeup_props.png),
[`cs_island_01_closeup_ground.png`](cs_island_01_closeup_ground.png);
fade checks: [`cs_island_01_side.png`](cs_island_01_side.png),
[`cs_island_01_below.png`](cs_island_01_below.png).

## Provenance

`cs_island_01.glb` is built from the actual Cyber Sleuth 3D field model
`DSDB/t3002f.geom` (+ `.skel`/`.name`), centered on the collision walkable floor
`DSDB/t3002c.geom` mesh 0 (bounds centre (−0.50, 1.51) CS, floor median
y = 0.084 CS → world y = 0), scaled by `2.6 / 63.0 = 0.041270` (2.6-unit
footprint; round-4 owner request, was 1.8). Textures: `t3002_tex1` (terrain,
raw engine UV), `t3002_obj1` (props); `t3002_lgt1` lightmap + vertex colours are
recorded but not baked (documented diffuse-only fallback). Full hashes in
`app/src/main/assets/digifarm/cs_islands/manifest.json`.

## What matches

* Same asset pieces as the reference lawn: green voxel grass tiles, lighter
  paths, blue rail loops, red/white fences, signs, palms, red/yellow flower
  decals, stone cliff strata and the blue data-crystal underside.
* Texture alignment verified in the close-ups: sign characters read upright
  (raw engine UV + decoded PNG, no flip), rails/flowers sit exactly on the lawn,
  palms/greenery cut out correctly.
* Scale: with the round-4 2.6-unit footprint the 0.091-unit resident proxies
  read proportionally small on the plateau, comparable to the shipped-island
  proxy baseline (`digi_farm_3d_shipped_proxies.png`) — the owner's "island too
  small relative to the digimon" issue is addressed.
* Dark grass/flower/shadow patches are authored in the source atlas and also
  appear in the reference lawn.
* Bottom fade: the cliffs/underside fade smoothly into the dark background via
  vertex-alpha fade primitives (see side/below previews); no hard silhouette and
  no culling holes.

## Known differences (expected for a debug placeholder)

* **Lighting:** the game multiplies the diffuse atlas by a baked lightmap
  (`t3002_lgt1`, UV2) plus vertex colours; this GLB ships the documented
  diffuse-only fallback (no fake shading), so it looks flatter/brighter.
* **Framing/camera:** the reference uses the game's own DigiFarm camera and 2D
  HUD; the placeholder uses the Tamers Lab farm-home camera and app HUD.
* **Reference is one expansion state** with props (volcano, "Rank MAX" sign)
  that are not part of `t3002f`'s mount list; island 01 is faithful to `t3002f`.
* **Fade** is a vertical vertex-alpha ramp (not the game's exact bottom
  treatment); it removes the hard silhouette.
* **Effect overlays:** the game's additive `OverlayColorSampler` pass has no
  glTF equivalent; those meshes are kept alpha-masked (removing them exposed
  larger holes). A few small dark quads can remain in extreme close-ups.
* **No sky/background layers:** the CS sky dome/void planes/cloud rings are
  excluded, so the app's dark purple void shows around the island.

## Theme previews (offline only)

[`cs_island_01_theme_vb_helper.png`](cs_island_01_theme_vb_helper.png),
[`_vb_lab.png`](cs_island_01_theme_vb_lab.png),
[`_vb_arena.png`](cs_island_01_theme_vb_arena.png),
[`_digimon_net.png`](cs_island_01_theme_digimon_net.png) show island 01's
textures recolored with the exact runtime recipe (luminance ramp between
structureDark/grid/energy/secondaryEnergy, emissiveFactor 1.0 dark / 0.94 light).
No per-theme GLBs are shipped; the runtime recolor is implemented by teammate
"theme-runtime".

## Bottom line

The placeholder reads as the actual Cyber Sleuth DigiFarm island rendered in the
Tamers Lab farm home at a size that fits the app residents, with correct
terrain/props textures and UVs, alpha cut-outs, doubleSided shells, a bottom
fade gradient, and offline palette previews. Missing baked lightmap shading and
the game HUD/framing are documented debug-placeholder limitations.
