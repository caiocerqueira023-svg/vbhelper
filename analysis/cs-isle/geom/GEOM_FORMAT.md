# DSCS `.geom` / `.skel` / `.name` byte format (as decoded for the DigiFarm islands)

Scope: the PC/Steam Cyber Sleuth model triple used by `digifarm_top01..05` and
`cam_farm_top01..04`, decoded from the unpacked `DSDB.steam.mvgl` copies in
`analysis/cs-isle/source/`. Parser: [`parse_dscs_model.py`](parse_dscs_model.py)
(Python 3 stdlib only). Output: [`island_geometry.json`](island_geometry.json).

All integers/floats are **little-endian**. Labels used below:

* **observed** — value/offset verified directly against these ten files (and they
  cross-check: section pointers tile the file exactly, all "always" constants hold).
* **inferred** — derived by the ported reference logic (e.g. quaternion→matrix,
  triangle-strip expansion) or from plausibility; not byte-proven.
* **unknown** — not decoded.

## Provenance / method

Media.Vision's DSCS format is undocumented in the retail game; this decode is a
port of the community reverse-engineering in **Pherakki/Blender-Tools-for-DSCS**
(MIT), specifically:

* `FileReaders/GeomReader/__init__.py` — file header, materials, cameras,
  inverse-bind matrices, texture names
* `FileReaders/GeomReader/MeshReader.py` — mesh header, vertex streams, polygons
* `FileReaders/GeomReader/VertexComponents.py` — vertex attribute definitions
* `FileReaders/GeomReader/MaterialReader.py` — shader uniforms
* `FileReaders/SkelReader.py`, `FileReaders/NameReader.py`

The readers' assumptions were re-verified against the bytes here: pointer math
lands on section boundaries, the "always 5123" (`GL_UNSIGNED_SHORT`) constant
holds, and every mesh/polygon section ends exactly where the next begins.

Variant: **PC/Steam** (`geom.filetype == 100`, `skel` magic `"20SE"`). The PS4
and *Megido* variants have different vertex dtypes and are not handled.

---

## 1. `.name` — node/material name table

| offset | type | field |
|---|---|---|
| 0x00 | u32 | `num_bone_names` |
| 0x04 | u32 | `num_material_names` |
| 0x08 | u32 × `num_bone_names` | `bone_name_pointers` (absolute file offsets) |
| … | u32 × `num_material_names` | `material_name_pointers` (absolute) |
| … | bytes | concatenated ASCII names |

Each pointer gives the start of one name; the string ends at the **next pointer in
file order** (or EOF). Confidence: **observed** (all pointers land on printable
ASCII starts; lengths match the gaps).

Observed examples:

* `digifarm_top01.name` (59 B): bones `["digifarm_top01", "digifarm01"]`
  (ptr 0x14, 0x22), materials `["digifarm_top01m"]` (ptr 0x2C).
* `cam_farm_top01.name` (62 B): bones `["Cam_farm_top01", "Cam_farm_top01_parentConstraint1"]`
  (ptr 0x10, 0x1E), materials `[]`.

The order of bone names matches the `.skel` bone indices.

## 2. `.skel` — node hierarchy + rest transforms

Header (0x40 bytes; pointers are **relative to their own field offset**, an odd
but consistent convention — use the formulas):

| offset | type | field | notes |
|---|---|---|---|
| 0x00 | char[4] | magic | `"20SE"` (observed) |
| 0x04 | u64 | `total_bytes` | == file size (224 here) |
| 0x0C | u32 | `remaining_bytes_after_parent_bones_chunk` | 16 here |
| 0x10 | u16 | `num_bones` | 2 |
| 0x12 | u16 | `num_uv_channels` | 0 |
| 0x14 | u32 | `num_bone_hierarchy_data_lines` | 2 |
| 0x18 | u32 | `rel_ptr` → end of bone-hierarchy section | 72 |
| 0x1C | u32 | `rel_ptr` → end of bone-defs section | 164 |
| 0x20 | u32 | `rel_ptr` → end of parent-bones chunk | 176 |
| 0x24 | u32 | `rel_ptr` → end of bone-name-hash section | 180 |
| 0x28 | u32 | `rel_ptr` → end of unknown-data-3 | 176 |
| 0x2C | u32 | `rel_ptr` → end of parent-bones section | 152 |
| 0x30 | u32 × 4 | zero padding | observed 0 |

Absolute section starts (inferred formulas, verified to tile the file):

```
bone_hierarchy_data = 0x18 + rel[0] - num_hierarchy_lines*16
bone_defs           = 0x1C + rel[1] - num_bones*12*4
parent_bones        = 0x2C + rel[5] - num_bones*2
bone_name_hashes    = 0x24 + rel[3] - num_bones*4
unknown_data_3      = 0x28 + rel[4] - num_uv_channels*4
```

Sections:

1. `bone_hierarchy_data`: `num_lines * 8` int16 (2 lines × 8 int16 here:
   `[0,-1]×4` and `[1,0]×4`). It duplicates the parent table in pairs; purpose
   **unknown** (Pherakki flags it as unknown too). Ignored for our use.
2. `bone_defs`: **12 floats per bone**: `quat (x,y,z,w)`, `position (x,y,z,1)`,
   `scale (x,y,z,1)`. Confidence: **observed** (wiggle quaternion norm = 1, the
   trailing 1.0s hold; the cam files' first quat × position decode to a sensible
   camera pose).
3. `parent_bones`: `num_bones` int16, parent index or **-1 = root**
   (observed `[-1, 0]`).
4. `unknown_data_1`: 1 byte per uv channel (absent here).
5. `bone_name_hashes`: `num_bones` u32. Match `.geom` mesh `name_hash` and
   `CameraData.bone_name_hash` → this is how a mesh/camera is bound to a node.
   Hash algorithm **unknown** (not needed; matching is by equality).
6. `unknown_data_3`: u32 per uv channel (absent here).

World transform: `world[i] = world[parent] * local[i]`, `local = T·R·S`
(column-vector convention); root world = root local (observed here: both island
bones and the camera helper are identity, the camera node carries the pose).
Camera nodes are authored Maya-style: **forward = −Z, up = +Y, right = +X**, and
a `_parentConstraint1` child node is present (identity).

Observed `digifarm_top01.skel`: bones `digifarm_top01` (root) and `digifarm01`
(child), both identity. Observed `cam_farm_top01.skel`: root `Cam_farm_top01`
quat `(-0.16351019, 0.00052297, 0.00008668, 0.98654151)`, pos
`(0.1, 29.1269, 101.30099)`, scale `(1,1,1)`; helper child identity.

## 3. `.geom` — meshes, materials, cameras

### 3.1 File header — 112 bytes (0x70)

| offset | type | field | good value / observed |
|---|---|---|---|
| 0x00 | u32 | `filetype` | **100** = PC/Steam |
| 0x04 | u16 | `num_meshes` | 1 |
| 0x06 | u16 | `num_materials` | 1 |
| 0x08 | u16 | `num_light_sources` | 0 |
| 0x0A | u16 | `num_cameras` | 0 (islands) / 1 (cam files) |
| 0x0C | u32 | `num_bones` | 2 |
| 0x10 | u32 | `num_bytes_in_texture_names_section` | 32 (one 32-byte string) |
| 0x14 | f32×3 | `geom_centre` | `(0, 0, 0)` |
| 0x20 | f32×3 | `geom_bounding_box_lengths` | `(4.8, 2.72, 0)` = **half-extents** |
| 0x2C | u32 | `padding_0x2C` | 0 |
| 0x30 | u64 | `meshes_start_ptr` | 0x70 |
| 0x38 | u64 | `materials_start_ptr` | 0x138 |
| 0x40 | u64 | `light_sources_ptr` | 0 |
| 0x48 | u64 | `cameras_ptr` | 0 (islands) / 0xB0 (cam files) |
| 0x50 | u64 | `bone_matrices_start_ptr` | 0x1A0 |
| 0x58 | u64 | `padding_0x58` | 0 |
| 0x60 | u64 | `texture_names_start_ptr` | 0x180 |
| 0x68 | u64 | `footer_data_start_offset` | 0 (no footer in these files) |

Note `geom_bounding_box_lengths` are the lengths **divided by 2** (max\|x\|,
max\|y\|): the quad spans ±4.8 / ±2.72 — the vertex bounds equal these values
exactly. Confidence: **observed**.

### 3.2 Mesh header — 104 bytes (0x68), one per mesh, consecutive from `meshes_start_ptr`

| offset | type | field | observed |
|---|---|---|---|
| 0x00 | u64 | `vertex_data_start_ptr` | 0xD8 |
| 0x08 | u64 | `polygon_data_start_ptr` | 0x11C |
| 0x10 | u64 | `weighted_bone_data_start_ptr` | 0x118 |
| 0x18 | u64 | padding | 0 |
| 0x20 | u64 | `vertex_components_start_ptr` | 0x128 |
| 0x28 | u16 | `num_weighted_bone_idxs` | 1 |
| 0x2A | u16 | `num_vertex_components` | 2 |
| 0x2C | u16 | `bytes_per_vertex` | 16 |
| 0x2E | u16 | `always_5123` | **5123** (`GL_UNSIGNED_SHORT`) |
| 0x30 | u8 | `max_vertex_groups_per_vertex` | 0 |
| 0x31 | u8 | `meshflags` | 5 (bit0 render, bit2 skinning ids consecutive) |
| 0x32 | u16 | `polygon_numeric_data_type` | 5 = triangle strip (4 = triangles) |
| 0x34 | u32 | `name_hash` | 0x85E710FF (= `digifarm01` node hash) |
| 0x38 | u32 | `material_id` | 0 |
| 0x3C | u32 | `num_vertices` | 4 |
| 0x40 | u32 | `num_polygon_idxs` | 5 |
| 0x44 | u32 | padding | 0 |
| 0x48 | u32 | padding | 0 |
| 0x4C | f32 | `bounding_sphere_radius` | 5.5171 |
| 0x50 | f32×3 | `mesh_centre` | (0,0,0) |
| 0x5C | f32×3 | `bounding_box_lengths` | (4.8, 2.72, 0) |

Section order in the file body: **all mesh headers first**, then per mesh:
vertex bytes → weighted-bone idx array → polygons → vertex-component descriptors.
(The mesh header may only be parsed once every header pointer is known.)
`num_polygon_idxs` counts **uint16 indices**, rounded up to a 4-byte boundary.
Confidence: **observed** (all pointers land exactly).

### 3.3 Vertex stream

Vertices are interleaved `bytes_per_vertex`-byte records; the layout is given by
one **8-byte descriptor per component**, read at `vertex_components_start_ptr`:

```
u8  vertex_type      (1 Position, 2 Normal, 3 Tangent, 4 Binormal, 5 UV,
                      6 UV2, 7 UV3, 9 Colour, 10 WeightedBoneID, 11 BoneWeight)
u8  flag/normalise
u16 num_elements
u8  dtype            (PC map: 6=f32, 11=f16, 1=u8)
u8  vertex_attr_value (= 20 on PC, unused here)
u16 data_start_ptr   (byte offset inside the vertex record)
```

Observed for the island quad: `Position f32 ×3 @0`, `UV f16 ×2 @12` → exactly the
16-byte stride. Values (all five islands identical):

```
v0 pos ( 4.8,  2.72, 0)  uv (0.997559, 0.997559)
v1 pos (-4.8,  2.72, 0)  uv (0.001999, 0.997559)
v2 pos (-4.8, -2.72, 0)  uv (0.001999, 0.439941)
v3 pos ( 4.8, -2.72, 0)  uv (0.997559, 0.439941)
```

Polygons: `[1, 1, 0, 2, 3]` as a **triangle strip** (leading degenerate) →
triangles `[[0,1,2],[0,2,3]]`. Both triangles are CCW seen from **+Z**, so the
plate's front face normal is **+Z**. Confidence: **inferred** (standard OpenGL
strip parity) but consistent with the camera being on the +Z side.

### 3.4 Materials

Each material is: **24-byte header** + `num_shader_uniforms × 24` + `num_unknown × 24`.

| offset | type | field |
|---|---|---|
| 0x00 | u32 | `name_hash` (matches a `.name` material name hash) |
| 0x04 | bytes[16] | `shader_hex` (raw 16 bytes, printed as four byte-reversed u32 words) |
| 0x14 | u8 | `num_shader_uniforms` |
| 0x15 | u8 | `num_unknown_data` |
| 0x16 | u16 | `enable_shadows` (1 here) |

Shader-uniform entry (24 B): 16-byte payload, `u8 role id`, `u8 num_floats`,
`u16 always_65280` (0xFF00), `u32 padding` (checked by the parser). When
`num_floats == 0` the payload is 3 uint16s (`[w0, w6, w7]`, rest zero).

Observed (island 01): `name_hash 0xF327222C`, shader `08810000_00000111_00000000_00000000`,
`ColorSampler` (`0x32`) = `[0, 1417, 0]` → diffusion texture **id 0**,
`DiffuseColor` (`0x33`) = `[1,1,1,1]`. No alpha/emissive/unlit uniforms → the
plate is rendered **opaque**. Texture names section: 32-byte NUL-terminated ASCII
strings, here `"digifarm_top01"`. Confidence: **observed** (constant 0xFF00 and
zero padding hold for all entries).

### 3.5 Cameras (present in `cam_farm_*` files)

`CameraData` = 0x30 bytes at `cameras_ptr + 0x30*i`:

| offset | type | field | cam_farm_top01 | top02–04 |
|---|---|---|---|---|
| 0x00 | u32 | `bone_name_hash` | 0x46110C34 | matches `Cam_farm_topNN` node |
| 0x04 | f32 | `fov` (raw) | 29.5984 | 36.2269 |
| 0x08 | f32 | `maybe_aspect_ratio` | 1.765 | 1.765 |
| 0x0C | f32 | `z_near` | 1.0 | 0.1 |
| 0x10 | f32 | `z_far` | 2000.0 | 2000.0 |
| 0x14 | f32 | `orthographic_scale` | 6.0 | 6.0 |
| 0x18 | u32 | `projection` | 0 = perspective | 0 |
| 0x1C | u32 | padding | 0 | 0 |

* `fov` unit: **unknown** (degrees is plausible: 29.6° / 36.2°; radians would be
  absurd). Treat as inferred.
* `maybe_aspect_ratio` = 1.765 = **exactly the plate aspect 9.6/5.44**, i.e. this
  is almost certainly the backdrop aspect ratio, which strongly suggests these
  four cameras are the backdrop/farm "top" framing cameras.
* Camera pose comes from the matching `.skel` node (rest pose), see
  `island_geometry.json → cameras[].camera.rest_*`.
* `cam_farm_topNN.anim` exists in DSDB (528–4592 B) → rest pose is probably only
  the first key of an animated camera.

### 3.6 Inverse-bind matrices (`.geom` tail)

`num_bones × 12 f32` at `bone_matrices_start_ptr` (3×4 row-major). All identity
for the island files → no skinning effect; the quad is effectively static.
Confidence: **observed** (identity values).

### 3.7 Footer

`footer_data_start_offset == 0` in all ten files → no footer. (Pherakki handles a
1052-byte unknown footer in 62% of other assets; irrelevant here.)

---

## 4. Confidence summary

| item | confidence | evidence |
|---|---|---|
| `.name` layout | observed | pointers + printable ASCII + gaps |
| `.skel` header/pointers/shear | observed | sections tile the 224-byte file exactly |
| bone rest TRS (quat,pos,scale) | observed | quat norms, trailing 1.0s, sensible cam pose |
| parent index table | observed | `[-1,0]` and name order |
| bone-hierarchy-data section semantics | unknown | plausible duplicate parent table |
| `.geom` header / mesh header | observed | every pointer lands on its section |
| vertex component descriptors | observed | stride/layout sum to `bytes_per_vertex` |
| vertex values / indices | observed | bounds match header exactly |
| triangle winding/CCW | inferred | strip parity + camera side |
| material uniforms | observed (ids parsed, semantics ported) | 0xFF00/zero padding hold |
| camera fov unit | unknown | plausible degrees |
| V-axis of engine textures | inferred | painted island renders upright under the GLB mapping used |

## 5. Reproduce

```
python analysis/cs-isle/geom/parse_dscs_model.py --summary
# writes analysis/cs-isle/geom/island_geometry.json
```

## 6. Unresolved

* In-game scene placement/scale of `digifarm_topNN` (evidence points to a ≈×10
  scene scale so the plate fills the `cam_farm_top01` frame; that scene asset is
  not in `.geom/.skel/.name` — it is game-code instantiation, not asset data
  (resolved: the `resources/media/M100..M104.mvgl` files are DSCS-encrypted
  OpenType/TTF fonts, not scene data — Lead/rea-exe; the five plates are the
  whole shipped island asset).
* `cam_farm_topNN.anim` and `digifarm_topNN.anim` contents (not decoded).
* `fov` unit; `material.unknown_data` semantics (absent in these files);
  `bone_hierarchy_data` purpose.
* The digit-farm *follow* cameras (`cam_farm_digi01..06`, `cam_farm_eat/far/goods`)
  exist in DSDB but are outside this task's inputs.
