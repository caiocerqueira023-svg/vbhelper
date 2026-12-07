# T1 — REA findings: CS executable, DigiFarm islands, `media/M1xx.mvgl`

Date: 2026-12-05. Analyst: teammate `rea-exe`. Scope: T1 of
[TEAM_PLAN.md](../TEAM_PLAN.md). Target is the user's **read-only** game install; the
install was only ever read (the `M1xx` probe works on copies under `%TEMP%`).

| item | value |
|---|---|
| target | `…\Digimon Story Cyber Sleuth Complete Edition\app_digister\Digimon Story CS.exe` |
| SHA-256 | `4999c81ee481f46b4ccd237004da862178c2f6cc715e7a87c792fd0a36959518` |
| format | PE32+ x86-64, native (not managed) |
| REA provider | Ghidra 12.1.4, `ephemeral-source-immutable`; no settings changes were needed (Ghidra startup completed within the default budget) |
| session note | Ghidra program checkpoint mode is disabled (REA default on this host): closing the session discards metadata edits only; the exe on disk is untouched. Evidence IDs below are from this one session. |
| evidence | `ev_…` IDs below are REA evidence records; addresses are image virtual addresses (image base `0x140000000`). |

## TL;DR (four answers)

1. **Exactly five DigiFarm islands ship.** The exe has a five-entry island-name table and
   builds exactly five island slots/scene objects; the DSDB archive confirmed here contains
   exactly `digifarm_top01..05` (and nothing beyond 05). The five island slots are assigned
   `digifarm_top01..05` **in ordinal order** by a loop (`slot i → digifarm_top0(i+1)`).
2. **`resources/media/M100..M104.mvgl` are NOT islands and NOT scene packs.** They are five
   **DSCS-encrypted font files** (4× OpenType/CFF + 1 TrueType), a Japanese/Chinese font
   set (`FOT-Skip Std B`, `デジ語フォント`, `DFPHeiBold-B5`, `FOTK-YDGothic 140`,
   `FOT-ドットゴシック16 Std M`). They decrypt with the same MDB1 `CRYPT_KEY_1/2` XOR
   keystream the game uses for `DSDB.steam.mvgl`; MVGLTools rejects them because the
   plaintext magic is `OTTO`/`0x00010000` (sfnt), not `MDB1`. Full proof:
   [mvgl_media_probe.md](mvgl_media_probe.md). **The earlier "M1xx might be the five
   DigiFarm scene packs" hypothesis is disproven.**
3. **The exe registers/assigns the five island models and the farm cameras by name, but the
   per-island placement/scale transform is not stored as a constant in the exe path traced
   here.** Five generic island scene objects (array at `this+0x188`, created 5× in
   `FUN_1401bc680`) each get their model assigned from the name table in `FUN_1401bd720`.
   Four `Cam_farm_top01..04` names are pushed into a camera vector and the first one
   (`Cam_farm_top01`) is loaded as the default farm camera; six `Cam_farm_digi01..06` names
   are inserted into a camera lookup container. Asset counts match the DSDB files exactly
   (4 top cameras, 6 digi cameras). No code that selects an island/camera *by farm index*
   was found in the exe — all five are instantiated; selection is data/script-driven.
4. **Islands are a flat 2D art plate inside a 3D farm scene — not a 3D island mesh and not
   a UI sprite.** The exe loads them as ordinary DSDB model resources (`.geom/.skel/.name/
   .anim`), and T2's decode of those assets (`analysis/cs-isle/geom/island_geometry.json`)
   shows `digifarm_topNN.geom` is a single 9.6×5.44 quad at z=0 with UVs into the bottom
   1024×576 band of the DDS; the cameras are real perspective cameras (fov ≈29.6°/36.2°).
   The remaining unknown is the **scene composition transform** (the ~×10 scale / offset
   needed to fill the camera): not in `.geom/.skel/.name`, **not in the M1xx media** (fonts),
   so the remaining candidates are the 128-byte `digifarm_topNN.anim`, script/field data, or
   hardcoded engine code not localized in this pass.

## 1. Five islands and the index → name mapping

### 1.1 The five-name table

`search_strings "digifarm_top"` (`ev_7eb1b01a8f146cfebefeadf481ea25e8ef0cabe855d1110fa7f43fdeb259d7d6`)
returns exactly five strings:

| string | address |
|---|---|
| `digifarm_top01` | `0x140a2b938` |
| `digifarm_top02` | `0x140a2b928` |
| `digifarm_top03` | `0x140a2b918` |
| `digifarm_top04` | `0x140a2b908` |
| `digifarm_top05` | `0x140a2b8f8` |

They are referenced from a **pointer array of exactly five entries** at `0x140a2b600`:

* `read_bytes 0x140a2b580` (`ev_454166c0515f9aa795e1b8c942fd27c0cfda84121e496d5719e843ac158c1ef0`)
  shows the table entries in order:
  `0x140a2b600: 0x140a2b938`, `+8: 0x140a2b928`, `+0x10: 0x140a2b918`,
  `+0x18: 0x140a2b908`, `+0x20: 0x140a2b8f8`.
* `xrefs 0x140a2b600` (`ev_2246d06fc04000cd15618cc1b89d4e3fa9e5897c60eb838efcd851db7401e493`)
  gives exactly three code references: `0x1401bd090`, `0x1401bd0a3` (inside
  `FUN_1401bcf60`) and `0x1401bd7fa` (inside `FUN_1401bd720`).
* Adjacent in `.rdata` (`read_bytes 0x140a2b800`,
  `ev_e3d70e1ac0596c1025ae1502ee3bdcbc0b6c151981f9d705aef3454bb0e68210`) sits the rest of
  the DigiFarm resource-name block: `Cam_farm_goods01` `0x140a2b8d0`,
  `Cam_farm_eat01` `0x140a2b8e8`, `farm_goods`, `Loc_icon_start/end`,
  `Loc_gimmick_start01..03`, `Loc_gimmick_end01..03`, `t3002sandbag00..02`, … — i.e. the
  table is part of the farm-scene resource list, not a generic string pool.

### 1.2 Registration of all five island models (static/init side)

`FUN_1401bcf60` (body `0x1401bcf60`–`0x1401bd6a4`) is the farm scene's resource
registration function (it also registers `EFF_UI_FARM_SUCCESS`, `EFF_UI_FARM_TRAINING`,
`Loc_food_OK/NG`, `Loc_icon_*`, …). Decompiled (`ev_b7cb1e377e3aa231257fd38db0c08d67f74b2e4f522e3feb2ba2779f68b48268`):

```c
ppuVar14 = &PTR_s_digifarm_top01_140a2b600;
do {
  FUN_1402b4a50(uVar6, 0x443, *ppuVar14, 0);   /* register resource (group id 0x443) */
  ppuVar14 = ppuVar14 + 1;
} while ((longlong)ppuVar14 < 0x140a2b628);   /* 0x140a2b628 = 0x140a2b600 + 5*8 */
```

The loop bound is a hard-coded address 5 pointers past the table start, i.e. **exactly five
registrations**. `FUN_1402b4a50` (`ev_a1f761ac6a38bad10555d26e6beb02b817a53cc1049a6f63f869a77b8e95e147`)
allocates a 0x58-byte resource descriptor, initialises it with (id, name) via
`FUN_1402b4150`, and appends it to the farm scene's `std::list`. So the game preloads all
five island models at farm-scene init.

Camera names are generated in the same function, and their counts match the shipped assets:

```c
/* 4 iterations: Cam_farm_top01..04 */
do { FUN_14014b330(local_78, 0x40, "%s%02d", "Cam_farm_top");  /* push_back to vector at this+0x168 */ }
while ((int)uVar12 < 4);
/* 6 iterations: Cam_farm_digi01..06 */
do { FUN_14014b330(local_78, 0x40, "%s%02d", "Cam_farm_digi"); /* insert into container at this+0x150 */ }
while ((int)uVar12 < 6);
```

(`"Cam_farm_top"` `0x140a2ba90`, xref `0x1401bd108`, `ev_3fe5e5a1a9587b966db1bec6e589cc943f8938112c29c841aea6b16ef5086b08`;
`"Cam_farm_digi"` `0x140a2baa0`.) It also directly registers the singletons `Cam_farm_eat01`
and `Cam_farm_goods01`.

### 1.3 Five island scene objects and the ordinal assignment loop

`FUN_1401bc680` (`ev_8da63bccb7b0c7c8da868598b420e482d4202087fb2d2ab67308ade0f987e615`, the
only caller of `FUN_1401bcf60`, `ev_1773412b53716bfba27e7f81ff64acffa447ca9f05f66ceb1c4a2f3b148ec103`)
is the farm scene constructor. It clearly encodes **five islands**:

* `lVar4 = 10;` loop → ten 0x350-byte objects (the ten Digimon slots; save layout
  `farm[5][10]`, SPEC.md §9);
* `lVar4 = 5; lVar5 = 5;` loop → for each of five islands: one 0x350-byte object
  (`FUN_1401b9b00`) plus three 0x2b0-byte objects (`FUN_1402c34b0`);
* `lVar5 = 5;` loop → five 0x370-byte objects (`FUN_1404deed0`) stored at `this+0x31`
  (`this+0x188`);
* finally `FUN_1401bcf60(param_1)`.

`FUN_1401bd720` (`ev_a8eeeafaab000c948ac112c4a3b31eec693198629e359969d3aa8da9aaae1f2f`,
body `0x1401bd720`–`0x1401bda17`) is the scene-init that consumes them. Its loop of five
reads the name table and assigns a model to island object `i` (assembly evidence):

```
0x1401bd7fa: LEA RSI,[0x140a2b600]      ; EBP = 5          (ev_3e5313be2917058e18812543d23187e5d690e8e7a5bf35a0280e52f6453d8201)
0x1401bd809: LEA RBX,[R14+0x188]        ; island-object array
0x1401bd812: MOV RDX,[RSI+RBX-0x188]    ; = table[i] = "digifarm_top0(i+1)"
                                         ;   (ev_f234a1394a6950b2d6c9f411e0bb1f3635dab8f2ede1e54c6bcc5139f412f173)
0x1401bd82f: CALL FUN_1404dfe80         ; (island_object_i, name_from_table, 0, 0, 0, 1)
```

So **ordinal slot `i` (0-based) → `digifarm_top0(i+1)`**, in ascending table order. This is
an exe-side assignment, not a script trick. (Whether slot 0 is the save game's "island 1"
is almost certain given the 1-based asset numbering and 5-entry save arrays, but the
save-index linkage itself lives in save data/scripts — see unknowns.)

The same function then:

* sets four floats on a sub-object of each island object: `[+0x88]=0.1f, [+0x8c]=0.1f,
  [+0x90]=0.1f, [+0x94]=1.0f` and a flag byte `[obj+0x2e5]=1` — **possible** material/colour
  (0.1,0.1,0.1,1) or transform components; semantics not established (unknown, not scale
  magnitude 10);
* loads the default camera: the camera vector at `this+0x168` was filled with
  `Cam_farm_top01..04`; `FUN_1402a8110(*(this+0x148), <vector[0]>, 0)` is called with the
  **first** element → default farm camera is `Cam_farm_top01`.

### 1.4 Consistency with the shipped assets (local read-only checks)

`analysis/cs-sleuth/extract/DSDB` (already unpacked) contains exactly:

| pattern | count | names |
|---|---|---|
| `digifarm_top*.geom` | **5** | `digifarm_top01..05` |
| `cam_farm_top*.geom` | **4** | `cam_farm_top01..04` |
| `cam_farm_digi*.geom` | **6** | `cam_farm_digi01..06` |
| `cam_farm_far*.geom` | 1 | `cam_farm_far01` |

and `digifarm_*` = 27 files: `digifarm_top01..05.{anim,geom,img,name,skel}` +
`digifarm_text.mbe` + `digifarm_food_text.mbe`. So the exe's 5/4/6 loop counts are exactly
the shipped asset families. (`cam_farm_far01` is *not* registered by this function — loaded
from somewhere else, unknown.)

## 2. `media/M100..M104.mvgl` — encrypted OpenType fonts, not island data

The exe formats `media/%s` and registers five media ids.

* `"media/%s"` at `0x140a45508`
  (`ev_3dd6019d076a06e1e97f88929bba57cc1b514db8d86f1d744b38a7fc46a15f7d`), referenced once,
  at `0x14027a445` inside `FUN_14027a400`.
* `"M100.mvgl"` at `0x140a455a8` (`ev_fede04114a7427b1f859328e84e6fa056a701bd99b3b67a2be5e0b13dfc43afa`),
  one xref at `0x140278483`; `M101/M102/M103/M104.mvgl` at `0x140a455d8/0x140a455c8/
  0x140a455f8/0x140a455e8` with xrefs `0x14027849c/0x1402784b5/0x1402784ce/0x1402784e7`
  (all inside `FUN_140278370`; evidence `ev_bad78554106059cd87373454507a85204393cfc5adf44efc1405b732893adb61`,
  `ev_65deb4c1afaa9261dc67831fb4b5d8d5c18d4dd8db1f34bfe0c3d3967ba6d423`,
  `ev_152e186760149f09012558f3efd48f9859800eee68a6649324b7d80be03fac97`,
  `ev_16f6f9d786d494507c5b5b5ad11138e6b3c92d3da6c57e9814f18f9fe940a7cb`).
* In `.rdata`, `M100.mvgl` is immediately followed by the resource-root string `"..\resources"`
  at `0x140a455b8`, then `M102/M101/M104/M103.mvgl`
  (`read_bytes 0x140a45000`, `ev_d447084cb3630efa8276a0ff9572d648cf2bc490882ffec2290bf3f25d8a6cbb`;
  `read_bytes 0x140a455f0`, `ev_7695609762184eb14772fdb3493656944f89445e00b133c68dfbdff96ebe0240`).

`FUN_140278370` (`ev_c67ad047b51a42538f14b56f683e7ffe32fab933eb04fb9dc18f370d5e8d7040`,
decompiled as `ev_c26c21c32902e4fcf6ea413628977337173d4a0356e67b01be3928d09ec9c512`, assembly
view `ev_091cf2b8f7d89abbbfbdb0e530a87a98662e180acd47cf005dda8835c0c5c69e`) is a startup
initialiser: `FUN_1404f8f30("..\\resources")` (set resource root), initialise the media
registry at `DAT_140f208b8`, then register five files (assembly):

```
0x14027847b MOVSS XMM3,[0x140ab11a4]  0x140278483 LEA R8,[0x140a455a8]  0x14027848a MOV EDX,0x64  CALL FUN_14027a400  ; M100, id 100, f=1.01
0x140278494 MOVSS XMM3,[0x140ab1138]  0x14027849c LEA R8,[0x140a455d8]  0x1402784a3 MOV EDX,0x65  CALL FUN_14027a400  ; M101, id 101, f=0.72
0x1402784ad MOVSS XMM3,[0x140ab1140]  0x1402784b5 LEA R8,[0x140a455c8]  0x1402784bc MOV EDX,0x66  CALL FUN_14027a400  ; M102, id 102, f=0.73
0x1402784c6 MOVSS XMM3,[0x140ab1170]  0x1402784ce LEA R8,[0x140a455f8]  0x1402784d5 MOV EDX,0x67  CALL FUN_14027a400  ; M103, id 103, f=0.85
0x1402784df MOVSS XMM3,[0x140ab1138]  0x1402784e7 LEA R8,[0x140a455e8]  0x1402784ee MOV EDX,0x68  CALL FUN_14027a400  ; M104, id 104, f=0.72
```

(`float` constants from `read_bytes 0x140ab1120`,
`ev_fce3802fc7a96c506918aae87e837841caf5c0666da98cf2ec92e90148ba3b16`; they come from an
ascending constant table and are stored per entry — plausible font/rendering scale, not
proven.)

`FUN_14027a400` (`ev_a7e7e976aaecbf4d56d6d9c137ba1ef500bda29ae36f1442176dfb64a147381d`):
`FUN_1404f4ed0(buf, "media/%s")` (format path) → `FUN_14052b3b0(&DAT_140f208b8, id, path, f)`.
`FUN_14052b3b0` (`ev_95c53ec57609d542af2cda707551ed89fec1b334589ff88b8dae27b9197f230f`) is a
fixed 8-entry registry: `{int id; char name[0x3c]; uint32 field;}` stride 0x44, count at
`+0x27c`, dedup by id. So at startup the game loads/registers five paths
`..\resources\media\M1xx.mvgl` (ids 100–104) into a small media table.

Then, locally, the files are high-entropy and NOT MDB1. The probe
([mvgl_media_probe.md](mvgl_media_probe.md)) XOR-decrypts them with the DSCS/MDB1 stream
cipher (`CRYPT_KEY_1[997]`/`CRYPT_KEY_2[991]` from
`analysis/cs-sleuth/dscstools/MVGLTools/include/MDB1.h`, offset-based) and obtains valid
sfnt fonts:

| file | plaintext magic | font family (`name` id 1) | tables |
|---|---|---|---|
| M100.mvgl | `OTTO` | `FOT-スキップ Std B` | CFF/GPOS/GSUB/VORG/vmtx… (CJK CFF) |
| M101.mvgl | `0x00010000` (TTF) | `デジ語フォント` (PostScript `digifont`) | glyf/morx/feat… (Digi-language font) |
| M102.mvgl | `0x00010000` (TTF) | `DFPHeiBold-B5` | glyf/mort… (Big5 Chinese) |
| M103.mvgl | `OTTO` | `FOTK-YDGothic 140` | CFF (Japanese gothic) |
| M104.mvgl | `OTTO` | `FOT-ドットゴシック16 Std M` | CFF (Japanese pixel font) |

Control: the same keystream applied to `resources/DSDB.steam.mvgl` turns
`0c 92 8d 60 …` into `4d 44 42 31 …` = `MDB1`, confirming the cipher. The five fonts are
the game's per-language text fonts in the `resources/media` folder (cf.
`analysis/cs-sleuth/dscstools/docs/notes.txt:9`, which already lists
`resources\media\*.mvgl → OpenType, Font files, encrypted`). **They have no relationship to
the DigiFarm islands; the 5:5 count is coincidence.**

## 3. Per-island plate placement / camera selection

* The exe assigns models and cameras by name only. The island-name table is consumed in two
  places: registration (`FUN_1401bcf60`) and per-slot model assignment
  (`FUN_1401bd720`). There is **no** code path that indexes the table by a farm/island index
  read from save data; all five island objects are instantiated in one farm scene and all
  four top cameras are registered at once.
* The default camera is the first registered camera name, `Cam_farm_top01`
  (`FUN_1402a8110(…, camera_vector[0], 0)` in `FUN_1401bd720`). Subsequent camera changes
  must be driven by script/data or by code outside this scene-init.
* The only numeric constants written into the island objects in this path are the
  `0.1,0.1,0.1,1.0` floats mentioned in §1.3; this is not the ≈×10 composition scale, and
  the field meanings are unproven.
* **No island-plate position/scale constant was found in the exe.** T2's decode shows the
  quad is 9.6×5.44 at z=0 and calls for ≈×10 to fill `Cam_farm_top01`; that transform must
  come from the 128-byte `digifarm_topNN.anim` (undecoded), script/field data, or engine
  code not localized here. It is **not** in the M1xx media files (fonts).

## 4. Confidence and explicit unknowns

High confidence (direct exe evidence + asset cross-check):

* exactly five islands; five-entry name table; five-island object construction; loop bound
  `0x140a2b628`;
* island slot `i` ↔ `digifarm_top0(i+1)` ordinal assignment;
* four `Cam_farm_top01..04` + six `Cam_farm_digi01..06` + `Cam_farm_eat01/goods01`
  registrations; default camera `Cam_farm_top01`;
* `M100..M104.mvgl` are DSCS-XOR-encrypted OpenType/TTF fonts, not islands/scenes.

Medium/low confidence / unknown (state these as open in integration work):

* save-slot index ↔ ordinal island slot (0-based save array vs 1-based asset number): inferred,
  not proven from save data in this pass;
* why `digifarm_top05` has no dedicated `cam_farm_top05` (5 islands, 4 top cameras); whether
  island 5 reuses a camera or uses another mechanism — unknown;
* semantics of the per-media floats (1.01/0.72/0.73/0.85/0.72) and of the island-object
  floats (0.1,0.1,0.1,1.0) — unknown;
* where the ≈×10 scene scale / plate offset lives (anim? field/script data? engine hardcode);
* `cam_farm_far01` and `cam_farm_digi01..06` usage (the latter are registered in a lookup
  container; not traced to a call site);
* exe decompilation is static; no runtime confirmation. Ghidra terminal-call/no-return
  assumptions are reported per-function by REA and were not independently verified.

## 5. What this means for the placeholder GLBs (T3/T4)

* **CS_ISLAND_1..5 is correct and safe**: the game itself defines exactly five islands and
  assigns `digifarm_top01..05` in order. Use `island index 1..5 → digifarm_topNN` directly.
* **Do not chase the M1xx media files.** They are fonts; there is no island scene data in
  them. No need to decrypt/inspect them further for the island task (and no need for
  MVGLTools modes beyond the existing DSDB unpack).
* The island asset is **a flat art plate (quad), not a 3D island mesh**, used inside a 3D
  farm scene with a perspective camera. A self-contained GLB with one `Island` node, an
  opaque unlit/emissive texture and the existing float animation is the right shape — this
  matches T2's geometry decode and the plan's GLB contract.
* For framing: the shipped farm camera is `Cam_farm_top01` (perspective, fov ≈29.6° if
  degrees, eye ≈ (0.1, 29.13, 101.3) in cam model space). T2's `world_scale_recipe`
  (`uniform_node_scale 0.4179`, painted island ≈1.9 world units wide, plateau top at y=0)
  stays the recipe; the CS in-game ×10 scale is a separate scene-composition value, so do
  not bake it into the placeholder GLB.
* The camera/plate transform unknown is presentational only: it affects how faithful the
  debug preview framing is, not whether the five islands exist or which texture is which.

## Evidence index (REA evidence IDs)

| topic | evidence ID(s) |
|---|---|
| `digifarm_top01..05` strings | `ev_7eb1b01a8f146cfebefeadf481ea25e8ef0cabe855d1110fa7f43fdeb259d7d6` |
| five-pointer table + neighbourhood | `ev_454166c0515f9aa795e1b8c942fd27c0cfda84121e496d5719e843ac158c1ef0`, `ev_e3d70e1ac0596c1025ae1502ee3bdcbc0b6c151981f9d705aef3454bb0e68210`, `ev_2246d06fc04000cd15618cc1b89d4e3fa9e5897c60eb838efcd851db7401e493` |
| `FUN_1401bcf60` registration 5 loop + cameras 4/6 | `ev_b7cb1e377e3aa231257fd38db0c08d67f74b2e4f522e3feb2ba2779f68b48268`, `ev_3fe5e5a1a9587b966db1bec6e589cc943f8938112c29c841aea6b16ef5086b08` |
| `FUN_1401bc680` five-island construction | `ev_8da63bccb7b0c7c8da868598b420e482d4202087fb2d2ab67308ade0f987e615`, `ev_1773412b53716bfba27e7f81ff64acffa447ca9f05f66ceb1c4a2f3b148ec103` |
| `FUN_1401bd720` per-slot assignment (`LEA RSI,table` / `MOV RDX,table[i]`) | `ev_a8eeeafaab000c948ac112c4a3b31eec693198629e359969d3aa8da9aaae1f2f`, `ev_3e5313be2917058e18812543d23187e5d690e8e7a5bf35a0280e52f6453d8201`, `ev_f234a1394a6950b2d6c9f411e0bb1f3635dab8f2ede1e54c6bcc5139f412f173`, `ev_ee8b2044d05ab29b81c6d1721be07c4cb6c8ce38e8121b7f93fd4ef68d6ed7c6` |
| `"media/%s"`, `M100..M104.mvgl`, `"..\resources"` strings | `ev_3dd6019d076a06e1e97f88929bba57cc1b514db8d86f1d744b38a7fc46a15f7d`, `ev_fede04114a7427b1f859328e84e6fa056a701bd99b3b67a2be5e0b13dfc43afa`, `ev_d447084cb3630efa8276a0ff9572d648cf2bc490882ffec2290bf3f25d8a6cbb`, `ev_7695609762184eb14772fdb3493656944f89445e00b133c68dfbdff96ebe0240` |
| `FUN_140278370` init + ids/float registration | `ev_100348f5ea1ac383724e49e08a103eaeef5e21923af9180aa98f83950d41edf7`, `ev_c67ad047b51a42538f14b56f683e7ffe32fab933eb04fb9dc18f370d5e8d7040`, `ev_091cf2b8f7d89abbbfbdb0e530a87a98662e180acd47cf005dda8835c0c5c69e`, `ev_fce3802fc7a96c506918aae87e837841caf5c0666da98cf2ec92e90148ba3b16` |
| `FUN_14027a400` path format + registry | `ev_a7e7e976aaecbf4d56d6d9c137ba1ef500bda29ae36f1442176dfb64a147381d` |
| `FUN_14052b3b0` 8-slot media registry | `ev_95c53ec57609d542af2cda707551ed89fec1b334589ff88b8dae27b9197f230f` |
| `FUN_1402b4a50` resource descriptor insertion (group 0x443) | `ev_a1f761ac6a38bad10555d26e6beb02b817a53cc1049a6f63f869a77b8e95e147` |
| `M…` xrefs (ids 100–104) | `ev_bad78554106059cd87373454507a85204393cfc5adf44efc1405b732893adb61`, `ev_65deb4c1afaa9261dc67831fb4b5d8d5c18d4dd8db1f34bfe0c3d3967ba6d423`, `ev_152e186760149f09012558f3efd48f9859800eee68a6649324b7d80be03fac97`, `ev_16f6f9d786d494507c5b5b5ad11138e6b3c92d3da6c57e9814f18f9fe940a7cb` |

Non-REA local checks used above: the read-only `resources/` + `extract/DSDB` listings;
`analysis/cs-sleuth/dscstools/docs/notes.txt`, `MVGLTools/include/MDB1.h`; T2's
`analysis/cs-isle/geom/island_geometry.json`. REA binary session was closed after this
analysis; the target on disk was never modified.
