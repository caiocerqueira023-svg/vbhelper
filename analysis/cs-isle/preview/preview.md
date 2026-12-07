# CS DigiFarm 3D islands — previews (T3/T6, temporary debug placeholder)

Status: **temporary debug placeholder**, not permanent product content. The five
Cyber Sleuth DigiFarm islands are the game's actual 3D field models converted to
self-contained GLBs for the Tamers Lab farm-home debug option.

Built by [`build_cs_farm.py`](../../../tools/digifarm/cs_farm/build_cs_farm.py) +
[`render_previews.py`](../../../tools/digifarm/cs_farm/render_previews.py) (+
offline [`theme_recolor.py`](../../../tools/digifarm/cs_farm/theme_recolor.py)).

## Round 5 fixes (critical device bugs)

1. **Index overflow (spikes/holes)** — fixed and validated in the builder:
   * vertices are deduplicated per primitive (island 05's props primitive went
     from 87,966 raw vertices to 34,836 unique);
   * primitives above 65,535 vertices would be written with UNSIGNED_INT (5125)
     indices — never silently truncated to 16-bit;
   * the builder asserts `max(index) < POSITION count`, the index component
     type, and that no triangle edge exceeds 0.3 world units (footprint 2.4).
     All five GLBs pass; worst triangle edge per island:

     | island | base tris | fade-overlay tris | overlay index ratio | worst edge (world) |
     |---|---|---|---|---|
     | 01 | 26,923 | 3,840 | 14.3 % | 0.153 |
     | 02 | 27,576 | 1,864 | 6.8 % | 0.111 |
     | 03 | 35,182 | 1,682 | 4.8 % | 0.088 |
     | 04 | 44,076 | 3,688 | 8.4 % | 0.080 |
     | 05 | 54,223 | 2,941 | 5.4 % | 0.070 |

   All base/overlay primitives are uint16-indexed because dedupe brought every primitive
   below 65,535 vertices (max 34,836); the uint32 path is asserted for larger
   meshes. `cs_island_05_side.png` / `cs_island_05_below.png` explicitly inspect
   island 05, which previously showed the spikes.
2. **No see-through underside** — the fade is now an **overlay on fully opaque
   base geometry**, not a face replacement:
   * base primitives keep ALL island faces opaque (3 base materials:
     `cs_island_NN_tex1_opaque`, `_tex1_mask`, `_obj1_opaque`) → the island can
     never show holes;
   * fade overlay primitives duplicate only the **bottom-band underside
     indices** (triangle centroid y < yBandTop where
     yBandTop = yMin + 0.35·(0 − yMin), i.e. the lowest ~35 % of the island
     height) and **share the base POSITION/TEXCOORD_0 accessors** (no vertex
     duplication); they add TEXCOORD_1 = (0.5, v) with
     v = clamp((yTop − y)/(yTop − yBottom)), yTop = 0;
   * fade materials are emitted only for roles that actually have bottom-band
     faces (`cs_island_NN_tex1_fade`; no unused materials). emissiveTexture =
     the shared embedded 4×256 RGBA gradient PNG (white RGB, alpha 0 at v=0 →
     1 at v=1, fade starting late at v>0.55) sampled with texCoord 0 (overlay
     TEXCOORD_0 carries the same gradient UVs), baseColorTexture = the same
     gradient PNG sampled with texCoord 1 (blending alpha), baseColorFactor
     [0,0,0,1], alphaMode BLEND, doubleSided. Emissive = white gradient RGB ×
     emissiveFactor = exactly the app/theme background colour;
   * emissiveFactor ships as the app background colour (linear #171327); the
     runtime theme sets it to the linearized theme background colour, so the
     bottom band fades exactly to the background colour like the Links rim;
   * the blend draw is small (overlay index ratio 4.8–14.3 % of base indices),
     addressing the device frame-rate drop caused by the old full-shell fade.

## Round 4 features (kept)

* **Scale**: `s = 2.4 / max(island size_x, size_z)` CS units (bigger than the
  ~1.9 Links island, no frame-side cropping). Resident height is 0.091 world
  units; `cs_island_0N_proxies.png` shows 5 grey 0.091-unit cylinders at y=0
  inside the play bounds (x ±0.68, z ±0.43), with
  `digi_farm_3d_shipped_proxies.png` as the same-proxy baseline.
* **Collision-floor centering**: x/z from `t300Nc.geom` mesh 0 bounds centre; y
  shifted so the median collision-floor surface sits at world y ≈ 0:

  | island | collision centre (x, z) CS | floor y (median) CS | scale | min y world |
  |---|---|---|---|---|
  | 01 | (−0.50, 1.51) | 0.084 | 0.038095 | −1.051 |
  | 02 | (3.14, 0.39) | 0.114 | 0.034279 | −0.940 |
  | 03 | (2.42, −11.38) | 0.060 | 0.025806 | −0.827 |
  | 04 | (−0.03, 0.75) | 0.000 | 0.025877 | −0.660 |
  | 05 | (−0.40, −3.03) | 0.088 | 0.019076 | −0.574 |

## Theme recolor recipe (identical to runtime `CsIslandThemeRecolor`, v5)

Owner request: "keep the original texture detail, shift its hue to the theme" +
"miss some actual colours and actual white". So only the island's dominant hue
family (grass/turf) moves to the theme; decorations (flowers, fences, paths,
water) and the genuine white/grey stone keep their authored colours.

Per image, per pixel, sRGB channels 0..1:

1. RGB → HSV (`h` 0..1, `s` 0..1, `v` 0..1).
2. Per IMAGE dominant hue: circular mean of pixel hues weighted by `s*v` over
   pixels with `alpha > 16` and `s > 0.15` (0 when nothing qualifies).
3. Hue-band weight: `full` shift within 0.08 turn (~29°) of the dominant hue,
   fading linearly to none at 0.22 turn (~79°):
   `w = clamp((0.22 - |shortestDelta(h, dominant)|) / 0.14, 0, 1)`.
4. `shiftedHue = themeHue + shortestDelta(h, dominant) * 0.25`;
   `newHue = mix(h, shiftedHue, w)` — outside the band the authored hue wins.
5. `S' = S * 0.97`, `V' = V * 0.97` (whites/greys stay white/grey; authored
   light/dark detail preserved).
6. HSV → RGB, alpha copied through byte-for-byte.

`themeHue` = hue of the theme `primary`/energy colour. The fade overlay
materials (`*_fade`) are **not** recolored: the runtime only sets their
`emissiveFactor` to the theme background (linearized sRGB, matching
`Colors.toLinear` in the viewport) so the bottom fades into the backdrop;
their baseColor/gradient alpha is untouched. `emissiveFactor` for turf remains
1.0 dark palettes / 0.94 light.

## Asset conventions

* Original per-material textures: `t300N_tex1` (1024² terrain) and
  `t300N_obj1` (512² props), embedded PNG, raw engine diffuse UV channel (no
  pre-flip; sign text upright in close-ups).
* Lightmap `t300N_lgt1` (UV2) and vertex colours recorded in the manifest but
  NOT baked (documented diffuse-only fallback; a future correct Blender-bake
  pass would do diffuse(UV) × lightmap(UV2) × vertexColour).
* Per-primitive alpha from interior-triangle texture-alpha sampling; solid
  terrain/props OPAQUE, additive overlay effect meshes MASK/BLEND;
  `doubleSided` everywhere.
* Background layers (>150 CS extent: sky dome/void planes/cloud rings; nil/clo1/
  env materials) excluded; app's dark purple void shows behind the island.
* Y-up, single node `Island` identity TRS; no lights/cameras; embedded
  textures; the app binds the bob to `Island` (amplitude scaled with island
  width for the placeholders) and the placeholder assets skip the shipped glow
  collector, so the theme recolor owns `emissiveFactor` (1.0/0.94 for turf, the
  theme background for the fade overlay).

## Previews

* `cs_island_01..05.png` — app FarmFraming.Home camera.
* `cs_island_01..05_proxies.png` — same camera + 5 resident proxies (0.091).
* `digi_farm_3d_shipped_proxies.png` — shipped Links island + same proxies.
* `cs_island_01_closeup_props.png` / `_closeup_ground.png` — texture alignment.
* `cs_island_01_side.png` / `_below.png` — fade overlay, no culling holes.
* `cs_island_05_side.png` / `_below.png` — island 05 (previous index-overflow
  case) inspected explicitly.
* `cs_island_01_theme_<palette>.png` — offline palette recolor previews (v5);
  `cs_island_theme_montage.png` combines the four.
* `cs_island_scale_montage.png` — island 01 + shipped island with the same
  0.091-unit resident proxies.
* `digi_farm_3d_shipped.png` — shipped island baseline (no proxies).

## Camera math

`Digifarm3dViewport.FarmFraming.Home`: yaw 0, pitch 0.42 rad, distance 2.94,
targetY −0.084; `DIGIFARM_FOCAL_MM = 50`; Filament `setLensProjection` uses a
24 mm-high sensor → vertical FOV 26.99°, horizontal FOV 46.21° at 16:9; eye
`(0, 1.11482, 2.68448)`, target `(0, −0.084, 0)`. Previews: Blender 5.0 Cycles
CPU 32 samples, 1280×720, background `DeepPurpleBgAlt #171327`.

## Known limitations (debug-only placeholder)

* **Lightmap/vertex-colour shading not reproduced** (diffuse-only fallback):
  flatter/brighter than the game at rank lighting.
* **HUD framing**: larger islands fill the lower frame; underside can run under
  the farm HUD (~184 dp bottom chrome).
* **Additive effect overlays** render masked rather than additive; a few small
  dark quads can remain in extreme close-ups.
* **Fade** is a bottom-band overlay: the base geometry stays fully opaque (no
  see-through) and a bottom-band BLEND overlay fades to the theme background
  (baked default = VB_HELPER background; runtime updates it per theme).
* Previews are authored at the palette emissive factor (1.0 dark / 0.94 light;
  fade = app background); the app reproduces the same theme recolor at runtime.

## Regenerating

```
python tools/digifarm/cs_farm/build_cs_farm.py
python tools/digifarm/cs_farm/theme_recolor.py       # offline theme previews only
blender -b --python tools/digifarm/cs_farm/render_previews.py
```

Deterministic; build intermediates go to `analysis/cs-isle/cs_farm_build/`
(never into `app/src/main/assets`). The builder writes
`app/src/main/assets/digifarm/cs_islands/manifest.json` plus the mirrored
`analysis/cs-isle/manifest.json`.
