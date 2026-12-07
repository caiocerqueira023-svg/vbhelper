# CS Digifarm islands — debug-only placeholder (team plan)

Status: **corrected 2026-12-05 (owner review)**. The owner rejected the painted-plate
placeholder: the request is the *actual 3D island models*, replacing the shipped
Digimon Links island. Discovery: the five Cyber Sleuth DigiFarm islands are five
separate 3D field models in DSDB — `t3002f`, `t3003f`, `t3004f`, `t3005f`,
`t3006f` (field `t30` subareas 2..6 in `field_area_para`; island N = `t300(1+N)f`).
They are being decoded and exported as five GLBs; see `VERIFICATION.md` and
`REMOVAL.md`. The earlier painting-based work (`digifarm_top01..05` plates, which
are the farms' *backdrop* art, not the island mesh) is superseded but kept as
analysis evidence.

## What the game data says (Lead recon, 2026-12-05)

* `analysis/cs-sleuth/extract/DSDB` is the already-unpacked `DSDB.steam.mvgl`
  (MVGLTools 2.2.0, `--game=dscs --mode=unpack-mvgl`; see
  `analysis/cs-sleuth/STATUS.md` §7).
* **3D islands (the deliverable):** `DSDB/t3002f.geom` … `t3006f.geom` (+`.skel`,
  `.name`, `.anim`), decoded with `geom/parse_dscs_model.py`: each is a 3D field
  with island terrain + props; textures per island `t300N_tex1` (terrain atlas,
  1024²), `t300N_obj1` (props atlas, 512²), `t300N_lgt1` (baked lightmap) plus
  shared `t3002_env` (sky), `t3002_clo1` (clouds), `t3002_nil` (void/white).
  `t3001f` is a different subarea (DigiLab-style panels, not a farm).
* Background art (not the 3D island): `DSDB/images/digifarm_top01..05.img`
  (1024² DDS) + tiny `digifarm_top01..05.{geom,skel,name,anim}` billboard plates,
  and `cam_farm_top01..04` farm cameras. These are the farms' painted backdrop /
  island-overview art; they are not a 3D island mesh.
* The save struct has exactly five islands (`farm[5][10]`, SPEC.md §9), and
  `digifarm_text.mbe` names "Farm Island"/"Add Islands"/"Farm Expansion".
* The PC executable (`app_digister\Digimon Story CS.exe`) contains the resource
  list `M100.mvgl`..`M104.mvgl` (loaded from `..\resources` / `media/%s`) plus the
  node names `digifarm_top01`..`05`.
* **Resolved (T1, 2026-12-05):** `resources/media/M100..M104.mvgl` are NOT island
  or scene packs — they are five DSCS-XOR-encrypted OpenType/TTF UI fonts
  (Japanese/Chinese). The exe registers exactly five islands and assigns
  `digifarm_top01..05` to island slots 0..4 ordinally. See
  `rea/REA_FINDINGS.md`.

## Deliverable contract (do not change without asking the Lead)

Runtime islands (Lead integrates them into the debug setting):

| debug id | asset |
|---|---|
| CS_ISLAND_1..5 | `digifarm/cs_islands/cs_island_01.glb` … `05.glb` |

GLB requirements (must load in the existing Filament viewport unchanged):

* Self-contained GLB, embedded PNG texture (no external .bin/.png siblings).
* Y-up canonical coordinates, same world scale as `digifarm/3d/digi_farm_3d.glb`
  (island ≈1.9 world units wide, walkable top at y=0, origin at island center).
* One node named `Island` so the existing float animation binds.
  Extra decorative nodes are allowed; missing `VoxelFragmentsNear*` /
  `VoxelBlockNear*` nodes only log warnings in `Digifarm3dViewport`.
* Unlit look: emissive/baked material (like the existing baked island), no
  lights in the GLB.
* Source provenance (image DDS SHA-256 + conversion command) in the manifest.

Source + previews (not shipped):

* `analysis/cs-isle/source/` — DDS originals copied?, PNG conversions, geometry
  JSON, SHA-256 manifest.
* `analysis/cs-isle/preview/` — Blender preview PNG per island from the farm-home
  camera (FarmFraming.Home: yaw 0, pitch 0.42 rad, distance 2.94, targetY -0.084;
  focal length `DIGIFARM_FOCAL_MM` in `Digifarm3dViewport.kt`).
* `tools/digifarm/cs_islands/` — deterministic build script (Blender 5.0) that
  regenerates the GLBs; same spirit as `tools/digifarm/build_assets.py`.

## Work streams

* T1 — REA on the game executable: the five-island mapping, the media M1xx
  loader/format, evidence for exactly five islands. `analysis/cs-isle/rea/`.
* T2 — decode the DSCS `.geom/.skel/.name` (and camera) files for the five
  islands so the art plate placement matches the game. `analysis/cs-isle/geom/`,
  `tools/cs-isle/`.
* T3 — build the five placeholder GLBs + previews. `app/src/main/assets/digifarm/cs_islands/`,
  `tools/digifarm/cs_islands/`.
* T4 — Lead: debug-only app integration (`DebugSettingsRepository` +
  `FarmHomeWorld` asset switch + farm HUD debug entry + strings + tests).
* T5 — Lead: build/test verification and removal note.

## Rules

* The user's game install is read-only input: never modify it; work on copies.
* Debug-only: the option is unreachable/ignored unless
  `DebugSettingsRepository.enabled` is true; it must reset to the shipped island
  when debug is turned off.
* Keep the shipped island the default and byte-identical when debug is off.
* No new dependencies; no architecture changes; keep CHANGELOG/TESTING docs in
  sync only where the project already requires it.
