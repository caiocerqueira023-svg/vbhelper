# STATUS — what the sources could not answer

Companion to `SPEC.md`. Everything below was either unanswerable from the two requested
repositories (+ the dependencies that were cloned to explain them), or is a source conflict that
needs a real save file to settle. The 2026-12-04 retail-data round resolved several items; §7
records the evidence.

## 1. Repository inventory used

| directory | repo | commit read | notes |
|---|---|---|---|
| `csee-switch-editor/` | `M1CR0H4CK3R/Digimon-Story-Cyber-Sleuth-Complete-Edition-Switch-Save-Editor` | HEAD of `main` (shallow) | C# WinForms editor, Switch only. 10 558-line `MainEditor.cs` read in full (via offset index), `Resources/*.txt` extracted |
| `giowgist/` | gist `GiowGiow/fb0010c3d3f2842cf2fd2185332ed423` | single revision | 558-line Python Switch→PC converter, depends on DSCSTools |
| `dscstools/` | `SydMontague/DSCSTools` | HEAD (shallow) | **dependency of the gist**; contains the save obfuscation routine and CLI |
| `refs/modloader/` | `SydMontague/DSCSModLoader` | HEAD (shallow) | **not a dependency** — cloned because it is the only public source of the *PC* save structs. Everything structural in SPEC.md §4–§9 comes from here |
| `refs/analogman/` | `AnalogMan151/DigimonSaveEditor` | HEAD (shallow) | Switch cheat script credited by the C# editor; independent offset check |
| `refs/lyfeonededge/` | `LyfeOnEdge/DigimonSaveEditor` | HEAD (shallow) | fork/wrapper of AnalogMan's script, no new facts |
| `edizon/` | `mininememine/EdizonForDigimonCyberSleuthCE` (author: Ukee) | files as found in the working tree | EdiZon config + script; **supplies the Switch title id `010014E00DB56000` and the `savedata` folder name**, and independently confirms money / party memory / scan / Field-Guide addresses. Its `Scripts_digimon.py` also confirms the 24-byte inventory stride at 0x3EB30 / 0xA02D0 |
| `tools/` | — | — | this analysis' own scripts: `layout.py`, `cipher.py`, `extract_tables.py`, `emit_spec_tables.py`, `extract_game_tables.py` + generated JSON |

Deleted after inspection: `greenmii/` (the 11 MB older version of the same C# editor; no unique
facts, `MainEditor.cs` there is 62 KB vs 585 KB in the maintained fork).

`refs/*` and `dscstools/` are third-party code; nothing is vendored into the app, they are only
evidence for SPEC.md.

## 2. PC format vs Switch format — the answer in one place

Same internal layout, same 0x240-byte Digimon records, same capacities. The format is not
"a PC format" and "a Switch format"; it is one struct with two packaging differences:

1. **Obfuscation** — PC files are byte-obfuscated (SPEC §3); Switch dumps are plaintext.
2. **32 bytes of size** — Switch `StorySave` is 0x617A0, PC is 0x61790 (16 extra bytes per story
   block, sitting inside `PlayerData` after +0x8C). Consequently the HM block base differs
   (0x6C7B0 vs 0x6C7A0) and the total file size differs (843 600 vs 843 568).

Everything the app reads or writes today is below `player + 0x8C`, i.e. **identical offsets**;
only the HM block needs the platform-dependent base.

**One handler is enough**: parameterise `(blockBase, storyStride)` and keep the record codec
platform-independent.

## 3. Not answerable from these repositories

| question | why | how to resolve |
|---|---|---|
| Full species id table (all ~1 000 ids, including the 548 gaps in 1…912) | the editor's table only lists obtainable Digimon (`species.json`: 366 entries) | **resolved 2026-12-04**: 375 playable species extracted from `digimon_farm_para`/`digimon_common_para` (see §7); full internal monster table still not needed |
| EXP curve per level, per-species stat growth | lives in the game archive, not the save | **resolved 2026-12-04**: `experience_table`/`lvup_para` extracted and validated against a real save (§7, SPEC §13) |
| Whether the game recomputes stats/EXP on load | would need a save + the executable | **resolved**: stored level/EXP/stats are shown as stored; EXP sits in its level's curve band (SPEC §13) |
| What `field4_0x4` / `field5_0x8` in a record mean | never written by any editor, unnamed in the struct dump | diff two saves |
| What `field43`, `field58`, `sortType/sortGeneration/sortName`, `growthType` do | idem | `growthType` resolved (index into `lvup_para`); the rest still unknown |
| `growthType` values vs growth curves | idem | **resolved**: see SPEC §13 |
| Whether the game validates anything about the file (`version`, size, slot metadata) | no validation code in any source; the game's own `loadSave` was not available | corrupt one byte at a time on a disposable save |
| Switch `slot_XXXX.bin` layout and size | only the PC struct is known (784 B); no Switch source reads the slot file | hexdump a real Switch dump |
| Switch `system_data.bin` | ignored by every tool here | not needed for this app |
| Per-Digimon evolution history (past forms) | there is no history array in the 0x240 record; the game derives its DigiLine view from `digiline1..4` + `seenData`, which no source decodes | diff a save before/after an evolution and watch story+0x444A0 (3 × 30 × 0x2F8) |
| Whether `010014E00DB56000` holds for every region's eShop release | EdiZon configs are per-title-id and this one was dumped from one region | check the folder name on the console (the game-name part is always present) |
| Japanese/non-ASCII name encoding | no source decodes non-ASCII text | manual test with a JP save |
| Exact order/authority of `isFilled`, `bankSize`, `uniqueId` when creating/deleting | the reference editor cannot create or delete Digimon at all | **partly resolved**: `isFilled` is the filled authority, `bankSize` is unlocked capacity (§7/SPEC §6.3). In-game acceptance of create/delete is still unverified |

## 4. Source conflicts / suspicious code

1. **The gist's `slot_*.bin` handling is not trustworthy.**
   * It searches the slot file for the literal ASCII bytes `"19, 84"`
     (`slot_pattern_start = "19, 84".encode("ascii")`, line 101) — that is text, not a hex
     pattern, and looks like a half-finished idea. If the search fails the script raises;
     if it succeeds at a random offset the file is padded by a random amount (lines 244-257).
   * It then pads the *front* of the file and rewrites `"843600"` → `"843568"`.
   * **What is real**: the two numbers are exactly the Switch and PC main-save sizes derived
     independently from the structs, so the slot file very likely stores the main save length as
     6 ASCII digits. **What is not real**: the padding logic. Do not port it. The app never
     changes the length, so it never needs to touch slot files.

2. **The gist's 4+4 removed 4-byte words** (0x4BA0C, 0x4BA9C, 0x4BACC, 0x4BB0C and their
   `+0x617A0` twins) match the 32-byte size delta, but nothing else in the checkout explains
   *what* those four values are. They fall inside `PlayerData` at +0x8C, +0x11C, +0x14C, +0x18C,
   i.e. inside position-vector fields. Treat the exact positions as medium confidence; the
   *existence* of a 16-byte-per-block delta is corroborated by the two independent Switch
   `hmOffset = 0x617A0` values versus the PC struct sum 0x61790.

3. **The C# editor writes short values into 32-bit fields** and pads nicknames to 19 bytes in a
   17-byte read window (SPEC §15.3). Do not mirror its widths; use the struct widths.

4. **The C# editor cannot create or delete Digimon** — it never writes `isFilled`. Any
   "add a Digimon" feature is new behaviour and must be verified in-game first.

5. **`convertPersonalityIDtoString` has a label bug** (`"Durable HP"` vs `"Durable (HP)"`), so
   round-tripping a personality through that editor can silently fall back to 1. Use the numeric
   values in SPEC §6.

6. **Enums are the editor's labels**, not decompiled game enums (`type`: 0 Free / 1 Virus /
   2 Vaccine / 3 Data; `element`: 0 Neutral … 8 Dark; `stage`: 0 Egg … 9 Boss). They are
   consistent with the game's UI and were cross-checked against `digimon_common_para` for every
   default-named owned record in the validation save (2026-12-04) — no mismatches.

## 5. Experiments that would settle the open items (one disposable save each)

1. **Create a Digimon** in an empty `bank` slot: set `isFilled=1`, `uniqueId = max+1`,
   `digimonId`, `level`, stats; leave `bankSize` unchanged → if the entry does not appear,
   increment `bankSize`. Record which one worked. **Still needed** — this is the remaining
   unverified part of the writer.
2. **Delete**: `isFilled=0` on a bank entry (with and without `bankSize--`). **Still needed**;
   retail evidence says `bankSize` is capacity, so it must not be decremented.
3. **Zero-fill vs leave**: delete a party member and see whether the game reuses the slot.
4. **HP scaling**: set `baseHP` to 100 and read the value shown in-game (expected 1 000).
   **Already corroborated** by real records (`baseHP × 10` display, plus trained bonus).
5. **Level/EXP independence**: set `level=99`, `exp=0`, load, win a battle → does EXP jump?
   Real records show EXP always inside the level's curve band; still worth a live test.
6. **Switch `slot_*`**: hexdump `slot_0000.bin`, look for ASCII `843600`.
7. **Version field**: read the first `u32` of a real Switch save (expected ≤ 0x100); useful as a
   structural sanity check when detecting platform. The real PC save has `version = 19`.

## 6. Risk notes for shipping

* The species/skill tables come from a repository with **no licence file**; they are game data.
  Keep attribution and treat redistribution as a legal question (SPEC §12).
* Never write files in place without a backup; the game silently replaces "corrupted" saves with
  a fresh one on some platforms (community reports), so a bad write can be destructive.
* Both `000N.bin` variants are accepted by the game **without any checksum**, so a partially
  written file is not detectable by the game until it fails to parse — write atomically.

## 7. Real-data resolution (2026-12-04)

A legitimate PC install and save were available locally. All game data came from
`DSDB.steam.mvgl` (MVGLTools unpack, MBE→CSV), and every claim below was checked against a real
`0000.bin` (843,568 B, PC container). The save was only read in memory; no writes to the user's
file. Nothing was taken from a ROM download or another person's save.

| old open item | answer |
|---|---|
| Full species table | 375 playable species in `digimon_farm_para` (ids incl. DLC); names still from the community table (366). Dummy placeholder ids 350, 360, 817–824, 900 have no names. |
| EXP curve per level / stat growth | `experience_table.mbe` (7 ranked curves: ids 1–5,7,8) and `lvup_para.mbe` (11 growth rows, gains after 100 level-ups). Formula in SPEC §13. |
| `growthType` meaning | Index into `lvup_para` (1…11). A record stores the same value the farm table gives its species. |
| `levelCurve` meaning | Index into `experience_table`; a stored EXP sits inside `[curve[level], curve[level+1])`. |
| HP scaling | `baseHP` stores displayed HP ÷ 10; display = stored × 10. Validated on level-1 and higher records. |
| Trained bonus display | HP: `(baseHP + trainedHP/100)*10`; other stats: `base + trained/100` (e.g. Angewomon trainedDEF 5600 → displayed DEF 120). |
| `bankSize` | **Unlocked bank capacity**, not the used/filled count: retail CS block had 125 with only 23 `isFilled` bank entries (HM: 50 with 0). `isFilled` is the only filled authority; writes must stay below capacity and leave `bankSize` untouched. |
| Create/delete `isFilled` semantics | Structural behaviour confirmed by the layout/struct copy code; **in-game acceptance of a created/deleted record is still unverified** (needs a disposable save booted in the game). Writer remains experimental there. |
| Whether the game recomputes stats/EXP | The stored level/EXP/stats are shown as stored; a record's EXP matches its level's curve band, and stats match the formula, so writers should supply both rather than rely on recomputation. |

Reproducing the data (paths relative to the repo; the game files themselves are not committed):

```
MVGLToolsCLI --game=dscs --mode=unpack-mvgl <install>/resources/DSDB.steam.mvgl <extract>/DSDB
MVGLToolsCLI --game=dscs --mode=unpack-mbe <extract>/DSDB/data/mon_para.mbe <out>/mon_para  # etc.
python analysis/cs-sleuth/tools/extract_game_tables.py --csv-root <out> \
    --out game-save-core/src/main/resources/com/tamerslab/gamesave/cyber_sleuth_stats.json
```

Validation tests are in `game-save-core`: `CyberSleuthGameDataTest` (always runs) and
`CyberSleuthRealSaveValidationTest` (opt-in, `CS_SAVE_DIR=<save folder>`; reads only, byte-exact
undo checks in memory).

## 8. Remaining unverified items

* In-game acceptance of **created** and **deleted** records (the only remaining experimental part).
* Switch container behaviour with a real Switch save (the container codec is validated by the
  crypto test vectors and synthetic fixtures; the real save available here was PC).
* Japanese/non-ASCII nickname encoding (the reader keeps exact bytes; only display may differ).
* HM versus CS story-block selection when creating a record: the editor uses a documented heuristic
  (block that already uses the requested container); there is no in-save API to pick the story.
