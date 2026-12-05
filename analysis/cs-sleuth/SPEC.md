# Digimon Story: Cyber Sleuth / Hacker's Memory (Complete Edition)
## Save-file format specification for a native Android reader/writer

Scope: raw save files the user picks on Android — **PC (Steam)** and **Nintendo Switch**.
Cyber Sleuth (CS) and Hacker's Memory (HM) are **two story blocks inside the same save file**,
so one file, one codec, one record layout serves both games and both platforms.

Status of every statement: **[CITED]** = taken from a source file in this directory,
**[DERIVED]** = arithmetic on cited structs, cross-checked against an independent editor,
**[GUESS]** = inference that needs a real save file to confirm. Open items: `STATUS.md`.

---

## 0. The numbers that matter

| | Switch save | PC (Steam) save |
|---|---|---|
| main save `000X.bin` | **843 600 bytes = 0xCDF50**, plaintext | **843 568 bytes = 0xCDF30**, obfuscated ("encrypted") |
| per-game block (`StorySave`) | **0x617A0** = 399 264 B | **0x61790** = 399 248 B |
| HM block base | **0x6C7B0** | **0x6C7A0** |
| CS block base | **0xB010** | **0xB010** |
| `slot_XXXX.bin` | not verified | **784 bytes = 0x310** (obfuscated, key `@Tokomon`) |
| `system_data.bin` | not verified | key `@Dagomon`, ignored by this app |
| header / magic | **none** — byte 0 is the version `u32` | same (after de-obfuscation) |
| compression | **none** | none |
| checksum / hash | **none found in any source** | none (the obfuscation is the only integrity layer) |

The **only** differences between PC and Switch are:
1. the byte obfuscation (PC only) — section 3;
2. a 32-byte size delta: **16 extra bytes per story block** on Switch, located in `PlayerData`
   after offset +0x8C (section 7), which also moves the HM block by −0x10 on PC.

Everything the app reads/writes (party, bank, farm, inventory, player money/name/rank)
sits **before** that delta, so **offsets are identical on both platforms for the CS block**;
for the HM block all offsets are simply `+0x6C7B0` (Switch) or `+0x6C7A0` (PC).

Both sizes are multiples of 16 (843 600 / 16 = 52 725; 843 568 / 16 = 52 723), which the
obfuscation routine requires (section 3.5).

---

## 1. Sources (all cloned under this directory)

| path | what it is | what it contributes |
|---|---|---|
| `csee-switch-editor/` | M1CR0H4CK3R, *Digimon-Story-Cyber-Sleuth-Complete-Edition-Switch-Save-Editor* (C# WinForms) | Switch absolute offsets, record stride 0x240, `hmOffset = 0x617A0`, enums, species/skill/item tables, exact read/write widths |
| `giowgist/digimon_cyber_sleuth_switch_to_pc_save_converter.py` | GiowGiow gist, Switch→PC converter | proves PC files are DSCSTools-encrypted, file names, the two save sizes encoded in `slot_*.bin` |
| `dscstools/` | SydMontague/DSCSTools (C++) — the tool the gist calls | **the obfuscation algorithm**, per-file keys, CLI |
| `refs/modloader/` | SydMontague/DSCSModLoader (C++) — *PC* mod loader, compiled against the game | **the authoritative PC structs** (`Savegame`, `StorySave`, `Digimon`, `PlayerData`, `DigiFarm`, `InventoryItem`), `static_assert` sizes, save I/O code (`CoSave.cpp`), save-dir/keys/slot-file size |
| `refs/analogman/` | AnalogMan/DigimonSaveEditor (Python) — Switch cheat script, credited by the C# editor | independent Switch offsets (inventory 0x3EB30, money 0x4B9B8, rank 0x4B9C0, HM mirror 0xA02D0/0xAD158/0xAD160), item layout, filled-item constant |
| `refs/lyfeonededge/` | GUI wrapper of the same script | none beyond AnalogMan |
| `edizon/` | Ukee's *EdiZonForDigimonCyberSleuthCE* (`Configs_010014E00DB56000.json`, `Scripts_digimon.py`) — the EdiZon script credited by the C# editor | **Switch title id**, save folder name `savedata`, `000\d+.bin` file regex, independent confirmation of money/party-memory/scan/field-guide addresses, Field-Guide state enum |
| `csee-switch-editor/Resources/*.txt` | game ID→name tables extracted from the editor binary resources | `species.json`, `skills.json` (this directory) |

`tools/` contains the reproducible work products:

* `tools/layout.py` → `tools/layout.json` — the whole layout, computed from the structs and
  **cross-checked against nine independent absolute offsets** used by three switch-side tools
  (all nine match exactly, see section 5).
* `tools/cipher.py` → `tools/cipher_test_vectors.json` — reference implementation of the PC
  obfuscation + test vectors for the Android unit tests.
* `tools/extract_tables.py` → `species.json`, `skills.json`.
* `tools/emit_spec_tables.py` — renders the tables in sections 4–6.

---

## 2. What files exist, and where users find them

### 2.1 PC (Steam)

[CITED] `DSCSModLoader` `CoSave.cpp:186-255` builds the file name as `"{}{:04}.bin"` and
`"{}slot_{:04}.bin"` inside `getSaveDirPath()`; the game saves one such pair per save slot.

[CITED] Save folder (community answer by Syd Montague, author of DSCSTools — Steam thread
`steamcommunity.com/app/1042550/discussions/0/3033725235494495997/`):

```
%LOCALAPPDATA%\BANDAI NAMCO Entertainment\Digimon Story Cyber Sleuth Complete Edition\Saved\SaveGames\<SteamID64>\
```

Files in that folder (one set per save slot):

| file | size | key | role |
|---|---|---|---|
| `0000.bin`, `0001.bin`, `0002.bin` | 843 568 B | `@Lilimon` | **the save** (both games) — this is what the app edits |
| `slot_0000.bin` … | 784 B | `@Tokomon` | load-screen metadata + timestamp; contains the main save's length as 6 ASCII digits |
| `system_data.bin` | ? | `@Dagomon` | global/system settings; ignore |

The gist iterates `for i in range(3)` and pairs `000i.bin` with `slot_000i.bin`
(`giowgist/...py:291-315`), so 3 slots is the observed configuration; treat the slot index
range as data-driven (any `000N.bin` in the folder is a save).

### 2.2 Nintendo Switch

[CITED] Both Switch editors read a **plaintext** `000X.bin` by absolute offset
(`csee-switch-editor/MainEditor.cs:84`, `refs/analogman/DigimonSaveEditor.py:16-33`) — the files
that JKSV / Checkpoint dump are already decrypted save data, no container layer, no header.

```
JKSV:        sdmc:/JKSV/Digimon Story Cyber Sleuth Complete Edition/<profile>/savedata/0000.bin
Checkpoint:  sdmc:/switch/Checkpoint/saves/<title-id> Digimon Story Cyber Sleuth Complete Edition/<n>/savedata/0000.bin
```

* [CITED] The game's save folder inside the save data is literally named **`savedata`**, and the
  files match the regex **`000\d+\.bin`** — `edizon/Configs_010014E00DB56000.json`
  (`"saveFilePaths": ["savedata"]`, `"files": "000\\d+.bin"`).
* [CITED] The Switch **title id is `010014E00DB56000`** — it is the file name EdiZon uses for the
  game's config (`edizon/Configs_010014E00DB56000.json`; EdiZon names configs after the title id,
  and this config edits CS + HM saves). That dump's region is not stated, so on a console with a
  different region the folder may carry another id; the folder *name* part is the reliable anchor.
* File names inside are the same as on PC (`0000.bin`, `slot_0000.bin`, `system_data.bin`).
* No encryption/decryption is needed for a Switch dump; the app must **not** obfuscate it.

### 2.3 In-app hint text (suggested)

> **Switch:** dump the save with JKSV or Checkpoint, open the `savedata` folder and pick `0000.bin` (843 600 bytes).
> **PC (Steam):** `%LOCALAPPDATA%\BANDAI NAMCO Entertainment\Digimon Story Cyber Sleuth Complete Edition\Saved\SaveGames\<your SteamID>\0000.bin` (843 568 bytes, encrypted — the app decrypts it).

---

## 3. PC container: the obfuscation ("save encryption")

### 3.1 Overview

* Whole file, in place, **no length change**, no header, no block table.
* Two passes: a per-16-byte-block **bit rotation** pass and a per-byte **XOR + add** pass.
* Key = `uint64` derived from a per-file ASCII password XOR a constant.
* Decrypt = rotate pass **then** XOR pass; encrypt = XOR pass **then** rotate pass (inverse order).
* The routine is the game's own (`dscs::encryptSaveFile`, exported by the executable and called
  by DSCSModLoader at `CoSave.cpp:243`), re-implemented in `dscstools/MVGLTools/SaveFile.cpp`.

### 3.2 Keys [CITED]

`dscstools/MVGLTools/SaveFile.cpp:18-45`, `refs/modloader/src/CoSave.cpp:199,230,243`

```
staticKey = 0x1415926535897932
dynamic   = uint64 little-endian read of the 8-byte ASCII password:

  file name                     password     uint64
  0000.bin / 0001.bin / ...     "@Lilimon"   0x6E6F6D696C694C40
  slot_0000.bin / slot_*.bin    "@Tokomon"   0x6E6F6D6F6B6F5440
  system_data.bin               "@Dagomon"   0x6E6F6D6F67614440

val  = dynamic XOR staticKey                       // 64-bit
key1 = 11 bytes of val at bit shifts
       [8, 48, 24, 0, 16, 3, 40, 21, 32, 47, 56]   // (val >> shift) & 0xFF
```

Note the shifts are **not** byte-aligned for `key1[5]` (>>3) and `key1[7]` (>>21).

### 3.3 Algorithm (exact)

Constants:

```
MAGIC_ROT   = 0x801302D26B3BEAE5   (128-bit)
MAGIC_INIT  = 0x3B2153E7529FE1FF   (128-bit)
MUL_SUM     = 0x72C62A25           // valueSum  -> /571 magic
MOD_7FFF    = 0x7FFF7FFF           // rotateParameter modulus
MUL_7FFF    = 0x40004001           // division by MOD_7FFF magic
MUL_DIV7    = 0x24924925           // rotateParameter / 7 magic
MUL_DIV11   = 0x2E8BA2E9           // i / 11 magic
MUL_SUM2    = 0xAB8F69E3           // charSum -> /191 magic, *0x41
MUL_INIT    = 0x10DCD              // init LCG multiplier
MUL_MOD_C   = 0xCFF7               // init = val mod 0xCFF7
STEP_INIT   = 0x0D                 // init LCG increment
```

Decrypt (`decryptSaveFile`, SaveFile.cpp:53-146):

```
init = val % 0xCFF7                     // via the 128-bit magic in the source
charSum = 0
# pass 1: rotate, 16-byte blocks, forward
initialVector   = (MAGIC_ROT * val) >> 78
rotateParameter = (uint32)val - initialVector * 0x7FED          // mod 2^32
for each block of 16 bytes (last block may be short):
    tmp2        = (rotateParameter * MUL_DIV7) >> 32
    rotateCount = ((((rotateParameter - tmp2) >> 1) + tmp2) >> 2) * 7 - rotateParameter - 1   // in [-7,-1]
    valueSum    = 0
    for each byte b in block:
        b = ror8(b, -rotateCount)      // rotate right by (-rotateCount) in 1..7
        valueSum += b
        store b
    tmp             = (MUL_SUM * valueSum) >> 40
    tmp2            = (uint32)((rotateParameter * MUL_INIT + 1) + 2 * (valueSum - tmp * 0x23B))   // mod 2^32
    rotateParameter = (tmp2 - ((MUL_7FFF * tmp2) >> 61) * MOD_7FFF) & 0xFFFFFFFF
# pass 2: xor/add, byte i = 0..size-1
for i in 0..size-1:
    keyOffset = i % 11                 // source computes it as i - ((i/11)+corr)*11
    b = buf[i]
    b -= (uint8)(((MUL_SUM2 * charSum) >> 39) * 0x41)
    b -= (uint8)charSum
    b ^= key1[keyOffset]
    b ^= (uint8)init
    buf[i] = b
    charSum += b                       // 32-bit, plaintext bytes
    tmp2 = (init * MUL_INIT + STEP_INIT) & 0xFFFFFFFF
    init = (tmp2 - ((MUL_7FFF * tmp2) >> 61) * MOD_7FFF) & 0xFFFFFFFF
```

Encrypt (`encryptSaveFile`, SaveFile.cpp:148-240) is the same two loops in the other order,
with the arithmetic inverted and `charSum` accumulated from the **plaintext** byte:

```
value = plain ^ (uint8)init
value = value ^ key1[keyOffset]
value = value + (uint8)charSum
value = value + (uint8)(((MUL_SUM2 * charSum) >> 39) * 0x41)
charSum += plain
# then the rotate pass, rotating LEFT by (-rotateCount), valueSum accumulated BEFORE rotating
```

Note the subtlety: in decrypt `valueSum` sums the **rotated** bytes and `charSum` sums the
**decrypted** bytes; in encrypt `valueSum` sums the bytes **before** rotation and `charSum` sums
the plaintext. That makes the two passes exact inverses.

### 3.4 Kotlin/Java port notes

* Use `Long` for 64-bit values and mask (`and 0xFFFF_FFFFL`) wherever the C++ uses `uint32_t`.
* The two 128-bit multiplications must be done with `BigInteger` (or split 64×64→128):
  * `(MAGIC_ROT * val) >> 78` — `MAGIC_ROT` and `val` are 128/64 bit → product up to 192 bit.
  * `(MAGIC_INIT * val) >> 64` — same.
  Then `toLong()`.
* `rotateParameter` arithmetic wraps at 32 bits (`(uint32_t)val - (initialVector * 0x7FED)`).
* `(uint8_t)x` casts mean `x and 0xFF` — easy to miss for `charSum` and `init`.
* A 843 568-byte file is ~843 k iterations × 2 passes: a few milliseconds in Kotlin on any
  phone; no need for JNI. Do it on a background dispatcher and stream the result.
* In-place byte arrays are fine: the game writes exactly `size` bytes; keep the length.

**Test vectors** (`tools/cipher_test_vectors.json`, produced by `tools/cipher.py`):

| case | key | size | plaintext generator | sha256(ciphertext) |
|---|---|---|---|---|
| `game_0x1000` | `@Lilimon` | 4096 | `(i*7+3)&0xFF` | `0ebf04d3df82625365eb5ea8a0421e44f3ebb446d7000594ece809e6277e739d` |
| `slot_0x310` | `@Tokomon` | 784 | `(i*13+11)&0xFF` | `eb6adf33db933cac008b83025a214bf05c6ffd634c8ed3d4605a807f7eb5ae69` |
| `system_0x100` | `@Dagomon` | 256 | `(255-i)&0xFF` | `1ba73c6ca78be04fed95de012531721f94ee91b71c5ed4f42d96d20e9791a517` |
| `game_real_size` | `@Lilimon` | 843 600 | `(i*31+7)&0xFF` | `56ce777b333cf988e53752faf97c653f5ad02c9cb756b89e664593e2ab5a4273` |

First 16 ciphertext bytes of `game_real_size`: `efc8528e0ea838cb458c21b39f0fdb9a`,
last 16: `9a289bc3dfdae33193835013326f5893`.

### 3.5 Size constraints [CITED]

`SaveFile.cpp:89-113` loops `while (remaining != 0) { … remaining -= 0x10; }` with `remaining`
a `uint32_t`; the last block may be shorter but the counter still subtracts 16. Therefore the
code only terminates correctly when **`size % 16 == 0`**. Both real sizes satisfy this.
The app should reject anything else with a clear message (or handle the tail itself, which the
game never produces).

---

## 4. File layout — `struct Savegame` (identical fields on both platforms)

[DERIVED] from `refs/modloader/include/dscs/Savegame.h:85-97` + the leaf structs, whose sizes
are pinned by `static_assert`s in the headers. The file **is** this struct: the PC loader does
`memcpy(gameSaveData->loadSave, buffer, size)` (`CoSave.cpp:200`) and the writer encrypts
`saveSaveSize` bytes straight out of the struct (`CoSave.cpp:238-244`) — no serialisation layer,
no pointers inside.

### A. Savegame (file) layout

| offset | size | field | notes |
|---|---|---|---|
| 0x00000 | 0x4 | `version` | 0x13 (19) on a freshly created PC save (`CoSave.cpp:403`) |
| 0x00004 | 0x9C8 | `flags[626]` | story/achievement flag bitfield (`u32[626]`, bit index = `flag>>5`, `flag&31`) |
| 0x009CC | 0xC80 | `seenData[400]` | Field Guide: `{u32 entryId; u16 seenState; u16 pad}` |
| 0x0164C | 0x190 | `work[100]` | `u32[100]`, second flag workspace |
| 0x017DC | 0x84 | `settings` | SettingsData (volumes, minimap, difficulty, custom BGM ids) |
| 0x01860 | 0x17C | `stats` | UserStatsData, `u32[95]` global counters |
| 0x019DC | 0xAC | `battleBoxData` | OnlineBattleBox_sub1 (PvP header) |
| 0x01A88 | 0x9588 | `battleBoxes[6]` | SaveBattleBox = 0x2C header + 11 × 0x240 records (PvP teams) |
| 0x0B010 | 0x617A0 / 0x61790 | `saveCS` | **StorySave — Cyber Sleuth** (Switch / PC) |
| 0x6C7B0 / 0x6C7A0 | 0x617A0 / 0x61790 | `saveHM` | **StorySave — Hacker's Memory** (Switch / PC) |
| 0xCDF50 / 0xCDF30 | | **EOF** | Switch 843 600 B / PC 843 568 B |

There is **no** file header, magic, version string, checksum or padding: byte 0 of the decrypted
file is the little-endian `version` word.

---

## 5. Per-game block — `struct StorySave`

[CITED] `Savegame.h:57-83`. Offsets are relative to the block base
(`0xB010` for CS; `0x6C7B0` Switch / `0x6C7A0` PC for HM).

### B. StorySave layout

| story offset | size | field | CS abs (0x0B010+) | HM abs Switch (0x6C7B0+) |
|---|---|---|---|---|
| 0x00000 | 0x640 | `scanData[400]` | 0x00B010 | 0x06C7B0 |
| 0x00640 | 0x2A300 | `bank[300]` | 0x00B650 | 0x06CDF0 |
| 0x2A940 | 0x4 | `bankSize` | 0x035950 | 0x0970F0 |
| 0x2A944 | 0x7148 | `farm[5][10]` | 0x035954 | 0x0970F4 |
| 0x31A8C | 0x18C0 | `party[11]` | 0x03CA9C | 0x09E23C |
| 0x3334C | 0x480 | `guest[2]` | 0x03E35C | 0x09FAFC |
| 0x337CC | 0x354 | `digiFarm` | 0x03E7DC | 0x09FF7C |
| 0x33B20 | 0xBB80 | `inventoryBag[2000]` | 0x03EB30 | 0x0A02D0 |
| 0x3F6A0 | 0x960 | `inventoryUnk1[100]` | 0x04A6B0 | 0x0ABE50 |
| 0x40000 | 0x960 | `inventoryUnk2[100]` | 0x04B010 | 0x0AC7B0 |
| 0x40960 | 0x10 | `pad1` | 0x04B970 | 0x0AD110 |
| 0x40970 | 0x2D0 / 0x2E0 | `player` | 0x04B980 | 0x0AD120 |
| 0x40C40 | 0x168 | `hackingSkills[30]` | 0x04BC50 | 0x0AD3F0 |
| 0x40DA8 | 0x8 | `pad2` | 0x04BDB8 | 0x0AD558 |
| 0x40DB0 | 0x20D0 | `questUnk1[350]` | 0x04BDC0 | 0x0AD560 |
| 0x42E80 | 0xAF0 | `questUnk2[350]` | 0x04DE90 | 0x0AF630 |
| 0x43970 | 0xAF0 | `questUnk3[350]` | 0x04E980 | 0x0B0120 |
| 0x44460 | 0x40 | `questUnk4` | 0x04F470 | 0x0B0C10 |
| 0x444A0 | 0x5910 | `digiline1[30]` | 0x04F4B0 | 0x0B0C50 |
| 0x49DB0 | 0x5910 | `digiline2[30]` | 0x054DC0 | 0x0B6560 |
| 0x4F6C0 | 0x5910 | `digiline3[30]` | 0x05A6D0 | 0x0BBE70 |
| 0x54FD0 | 0x168 | `digilineUnk[90]` | 0x05FFE0 | 0x0C1780 |
| 0x55138 | 0xC648 | `digiline4[90]` | 0x060148 | 0x0C18E8 |
| 0x61780 | 0x10 | `pad3` | 0x06C790 | 0x0CDF30 |

Cross-checks that pin this table ([DERIVED], all six exact):

| anchor | value used by a Switch editor | computed |
|---|---|---|
| CS `party[0]` | 0x3CA9C (`MainEditor.cs:84`) | 0x3CA9C ✓ |
| CS `inventoryBag[0]` | 0x3EB30 (`analogman:16`) | 0x3EB30 ✓ |
| CS `player` | 0x4B980 (`MainEditor.cs:1655`) | 0x4B980 ✓ |
| CS `money` | 0x4B9B8 (EdiZon + `analogman:23`) | 0x4B9B8 ✓ |
| CS `scanData[0]` | 0xB010 (EdiZon "Digimon (Cyber Sleuth)") | 0x00B010 ✓ |
| CS `seenData[0]` | 0x9CC (EdiZon "Field Guide") | 0x0009CC ✓ |
| HM `party[0]` | 0x9E23C (`MainEditor.cs:1681`) | 0x9E23C ✓ |
| HM `inventoryBag[0]` | 0xA02D0 (`analogman:17`) | 0xA02D0 ✓ |
| HM `player` | 0xAD120 (`MainEditor.cs:3247`) | 0xAD120 ✓ |

Also `hmOffset = 0x617A0` (`MainEditor.cs:34`) equals exactly `sizeof(StorySave)` on Switch —
i.e. the two "games" are the same struct stored twice back-to-back.

**Do not write** the `quest*`, `digiline*` blobs: their inner structs are dump-derived and the
layout beyond `player` is where the PC/Switch 16-byte delta lives.

---

## 6. The Digimon record

Every stored Digimon — party, bank, farm resident, guest, PvP team member — is the **same
0x240-byte record**:

```c
struct BankSaveEntry {      // 0x240 = 576 bytes
    bool     isFilled;      // +0x00
    uint8_t  pad[3];        // +0x01
    uint32_t field4_0x4;    // +0x04  unknown / opaque
    uint32_t field5_0x8;    // +0x08  unknown / opaque
    Digimon  digimon;       // +0x0C  0x234 = 564 bytes
};
struct FarmSaveEntry {      // 0x244 = 580 bytes  (farm[] only)
    bool isFilled; uint8_t pad[3]; uint32_t f4, f5, f6; Digimon digimon;   // Digimon at +0x10
};
```

[CITED] `Savegame.h:16-45`, `DigimonContext.h:28-81,119-120` (`static_assert(sizeof(Digimon)==0x234)`).

### C. Digimon fields (absolute = record + 0x0C + n)

| record off | size | field | notes |
|---|---|---|---|
| 0x00C | 4 | `uniqueId` | per-save local id (see 6.4) |
| 0x010 | 4 | `digimonId` | **species id** — use `species.json` |
| 0x014 | 4 | `element` | 0 Neutral, 1 Fire, 2 Water, 3 Plant, 4 Electric, 5 Earth, 6 Wind, 7 Light, 8 Dark |
| 0x018 | 4 | `type` | 0 Free, 1 Virus, 2 Vaccine, 3 Data *(editor's mapping, `MainEditor.cs:7114-7136`)* |
| 0x01C | 4 | `stage` | 0 Egg, 1 Training I, 2 Training II, 3 Rookie, 4 Champion, 5 Ultimate, 6 Mega, 7 Ultra, 8 Armor, 9 Boss |
| 0x020 | 72 | `name` | ASCII, zero-padded (the reference editor only reads/writes 17 bytes) |
| 0x068 | 2 | `memoryCost` | party memory cost |
| 0x06A | 2 | `field19` | unknown |
| 0x06C | 2 | `sortType` | UI sort key |
| 0x06E | 2 | `field23` | unknown |
| 0x070 | 2 | `sortGeneration` | UI sort key |
| 0x072 | 2 | `sortName` | UI sort key |
| 0x074 | 2 | `level` | current level |
| 0x076 | 2 | `levelCapBonus` | editor labels this "Max LVL" |
| 0x078 | 2 | `levelCapBase` | editor labels this "Extra Max LVL" (semantics unverified) |
| 0x07A | 2 | `field32` | unknown |
| 0x07C | 4 | `exp` | stored EXP (game does not recompute it from level) |
| 0x080 | 4 | `growthType` | growth-curve id; never written by any editor |
| 0x084 | 4 | `personality` | 1 Durable(HP) 2 Lively(SP) 3 Fighter(ATK) 4 Defender(DEF) 5 Brainy(INT) 6 Nimble(SPD) 7 Builder(Dev) 8 Searcher(Inves) |
| 0x088 | 4 | `currentHP` | |
| 0x08C | 4 | `baseHP` | **displayed HP = stored × 10** (editor divides by 10 when writing) |
| 0x090 | 2 | `trainedHP` | **displayed bonus = stored ÷ 100** (editor multiplies by 100) |
| 0x092 | 2 | `field43` | unknown |
| 0x094 | 4 | `currentSP` | |
| 0x098 | 4 | `baseSP` | 1:1 |
| 0x09C | 2 | `trainedSP` | ÷100 convention (editor) |
| 0x09E | 2 | `baseATK` | 1:1 (`baseOff_0x92` in the header) |
| 0x0A0 | 2 | `trainedATK` | ÷100 convention |
| 0x0A2 | 2 | `baseDEF` | |
| 0x0A4 | 2 | `trainedDEF` | |
| 0x0A6 | 2 | `baseINT` | |
| 0x0A8 | 2 | `trainedINT` | |
| 0x0AA | 2 | `baseSPD` | |
| 0x0AC | 2 | `trainedSPD` | |
| 0x0AE | 2 | `abi` | **ABI / aptitude** (0–200) |
| 0x0B0 | 2 | `cam` | **CAM / friendship** (0–100) |
| 0x0B2 | 2 | `field58` | unknown |
| 0x0B4 | 8×6 | `move[6]` | **equipped skills**: `{u32 kind; u32 skillId}` |
| 0x0E4 | 8×20 | `learnedMoves[20]` | learned pool, same 8-byte shape |
| 0x184 | 8×20 | `overflowMoves[20]` | extra pool — untouched by every editor, leave alone |
| 0x224 | 4 | `supportSkill` | support-ability id (`Support Skills.txt`) |
| 0x228 | 2 | `numEquipSlots` | 0–3 |
| 0x22A | 2×3 | `equip[3]` | equipment ids (`Equipment.txt`) |
| 0x230 | 2 | `accessory` | accessory id (`Accessories.txt`) |
| 0x232 | 2 | `leaderOfFarm` | farm-leader flag / island index |
| 0x234 | 2 | `totalTrainedHP` | lifetime training totals |
| 0x236 | 2 | `totalTrainedSP` | |
| 0x238 | 2 | `totalTrainedATK` | |
| 0x23A | 2 | `totalTrainedDEF` | |
| 0x23C | 2 | `totalTrainedINT` | |
| 0x23E | 2 | `totalTrainedSPD` | |
| 0x240 | | end of record | |

Notes on widths — the C# editor is sloppy here and the app should not copy it:
it writes `short`s into `u32` fields (species, element, type, stage, personality, supportSkill,
currentHP/baseHP/currentSP/baseSP) so the upper 2 bytes keep whatever was there. **Write the full
declared width, little-endian.**

### 6.0 Evolution / form data

The record stores only the **current form** (`stage`, +0x01C) and the current stats. There is
**no per-Digimon evolution-history array** in `Digimon` — no list of past forms, no "devolution"
table. The game's DigiLine/Field-Guide views are derived from other save sections
(`digiline1..4` at story+0x444A0, 3 × 30 `DigilineEntry` records of 0x2F8 bytes each with
`int8 string[80]` / `string2[152]`, plus `seenData`), and those structures were not decoded by any
source here. If the app needs "evolution history", it must come from those `digiline` entries —
unverified, see `STATUS.md`.

### 6.1 Skill slots

`move[n]` / `learnedMoves[n]` are two `u32`s:

| +0 | `kind` | 0/1 = normal (the editor shows it as an "inherited" checkbox); **`0xFFFFFFFF` = empty slot** |
| +4 | `skillId` | id from `Skills.txt` (`skills.json`); 0 = none |

[CITED] `MainEditor.cs:3433-3441` — when the user selects "(None)" it writes `-1` into the
`kind` word and `0` into the id word; when reading, `kind > 1` means "empty"
(`MainEditor.cs:249-260`). For a newly created Digimon write `0/0` for unused slots, or
`0xFFFFFFFF/0` to match the game's own "empty" convention.

### 6.2 Filled / empty

* `isFilled` (record +0x00) is the only in-file flag. The reference editor checks it before
  reading a party slot (`MainEditor.cs:84-85`) and **never writes it** — it cannot create or
  delete Digimon.
* To clear a slot: write `isFilled = 0` and zero the record **[GUESS]** (the game copies all
  300 bank entries into memory regardless, `CoSave.cpp:270-271`, so `isFilled` is what the UI
  filters on).
* To create: set `isFilled = 1`, fill the fields, set a fresh `uniqueId`, and for the bank use
  an empty slot below `bankSize` (the unlocked capacity — see 6.3; do not rewrite `bankSize`).

### 6.3 `bankSize`

`u32` at story+0x2A940 (CS 0x35950, HM 0x970F0). The game reads it into
`digimon->bankSize` (`CoSave.cpp:272`) and writes it back (`CoSave.cpp:370`).

**[RESOLVED by a retail save, 2026-12-04]** it is **not** the filled-record count: a real PC save
had `bankSize = 125` in the CS block with only **23** `isFilled` bank entries (HM block: 50 with 0
filled). It is the number of **unlocked bank slots (capacity)**. `isFilled` on each record is the
only authority for whether a slot holds a Digimon.

* Create: find the first `isFilled = 0` slot whose index is `< bankSize` (do **not** write past the
  unlocked capacity) and leave `bankSize` unchanged.
* Delete: set `isFilled = 0` and zero the slot; leave `bankSize` unchanged.

### 6.4 Local id allocator

`uniqueId` (record +0x0C) is a per-save handle for the Digimon; no next-id counter exists
anywhere in the save structs. Recommendation: new id = `max(uniqueId over all records of that
story block) + 1`, starting at 1 if the block is empty. **[DERIVED/GUESS]** — the game tolerates
arbitrary ids in practice (the reference editor never touches the field), but duplicates are
untested.

There are no save counters, revision numbers, or checksums anywhere in the file. The only
"counter"-like fields are `PlayerData.clearNum` (NG+ count), `PlayerData.playtime`, and the
`time_t` at the end of `slot_XXXX.bin`.

---

## 7. Player state — `struct PlayerData` (0x2D0 PC / 0x2E0 Switch)

[CITED] `refs/modloader/include/dscs/GameContext/Player.h:17-90`, `static_assert == 0x2D0`
(line 107). Absolute base: CS `0x4B980`, HM `0xAD120` (Switch) / `0xAD110` (PC).

| player off | size | field | notes |
|---|---|---|---|
| 0x000 | 4 | `playerSex` | 1 = Male, 2 = Female (`MainEditor.cs:7496-7513`) |
| 0x004 | 40 | `name` | ASCII, zero-padded (editor reads 7 bytes for CS, 8 for HM) |
| 0x02C | 4 | `controlPlayerType` | |
| 0x030 | 8 | `playtime` | `double` (seconds, [GUESS]) |
| 0x038 | 4 | `money` | yen, `u32` — editor max 9 999 999 |
| 0x03C | 4 | `hackerPoints` | CS: "CSP"; HM: "Hacker Points" |
| 0x040 | 4 | `hackerLevel` | rank 0…20 (thresholds below) |
| 0x044 | 4 | `maxPartyMemory` | editor sets 255 |
| 0x048 | 4 | `storyProgress` | |
| 0x04C | 4 | `clearNum` | NG+ / clear count |
| 0x050 | 4 | `mapId` | |
| 0x054 | 4 | `submapId` | |
| 0x058 | 8 | pad | |
| 0x060 | 16 | `position` | 4 floats |
| 0x070 | 16 | `rotation` | 4 floats |
| 0x080 | 4 | `cameraZoom` | float |
| 0x084 | 8 | pad | |
| 0x08C | 64 | `digiPosition[4]` | 4 × 4 floats |
| 0x0CC | 64 | `digiRotation[4]` | 4 × 4 floats |
| 0x10C | 4 | `currentArea` | |
| 0x110 | 4 | `unkAreaId` | |
| 0x114 | 4 | unknown | |
| 0x118 | 16 | `field256` | 4 floats |
| 0x128 | 28 | pad | |
| 0x144 | 64 | `field300[4]` | 4 × 4 floats |
| 0x184 | 64 | `field368[4]` | 4 × 4 floats |
| 0x1C4 | 4 | `fieldGuest` | |
| 0x1C8 | 8 | `clothModelName` | |
| 0x1D0 | 8 | `field430` | `double` |
| 0x1D8 | 248 | `field431` | opaque |

**PC ↔ Switch delta [DERIVED]:** on Switch `PlayerData` is 16 bytes longer, because four extra
4-byte values sit at player offsets **+0x8C, +0x11C, +0x14C, +0x18C**
(the converter gist deletes exactly these four words per block:
`giowgist/...py:87-96` → absolute 0x4BA0C, 0x4BA9C, 0x4BACC, 0x4BB0C and their
`+0x617A0` mirrors). Consequences:

* Every field **before +0x8C** (sex, name, money, points, rank, party memory, story progress) is
  at the same offset on both platforms ✔ (this is everything the app edits today).
* Every field **after** that point is 4 bytes lower on PC per skipped word, and the whole HM
  block moves by −0x10. Rather than model this, **detect the platform from the file size** and
  refuse to touch anything past `player + 0x8C`.

Hacker-rank thresholds (CS CSP / HM Hacker Points), from the editor's validation
(`MainEditor.cs:10272+`): `0, 1000, 3000, 5000, 7000, 9000, 11000, 13000, 15000, 17000, 20000,
23000, 26000, 29000, 32000, 35000, 38000, 41000, 44000, 47000, 50000` for ranks 0…20.

---

## 8. Inventory — `struct InventoryItem` (24 bytes)

[CITED] `GameContext/Inventory.h:8-18`; capacity 2000 (+ two 100-slot bags). Base: CS `0x3EB30`,
HM `0xA02D0`.

| item off | size | field | notes |
|---|---|---|---|
| 0x00 | 4 | `isFilled` + 3 pad | the game/cheat scripts write the word **`0x3F800001`** for a filled slot (`analogman:95`) — keep that constant |
| 0x04 | 4 | `slotIndex` | index of the slot itself (`analogman` writes `i`) |
| 0x08 | 4 | `bag` | item category: 0 usable, 1 equipment, 2 farm, 3 key, 4 medal, 5 accessory (`analogman:18`) |
| 0x0C | 4 | `id` | item id (`Items.txt`) |
| 0x10 | 4 | `sortValue` | scripts copy the item id here |
| 0x14 | 2 | `quantity` | 0…999 |
| 0x16 | 2 | unknown | |

For reference, `Items.txt` has 1199 entries but is **not** part of the deliverables; it ships
with the editor under `csee-switch-editor/Resources/Items.txt`.

---

## 9. DigiFarm — `struct DigiFarmData` (0x354)

[CITED] `GameContext/DigiFarm.h:7-60`. Base: CS `0x3E7DC`, HM `0x9FF7C` (Switch).
The five islands are `[5]`, each 0xA8 bytes, then 12 bytes of trailer.

| entry off | size | field | notes |
|---|---|---|---|
| 0x00 | 4 | `isUnlocked` + 3 pad | island unlocked |
| 0x04 | 4 | `farmId` | |
| 0x08 | 4 | `level` | island level |
| 0x0C | 20 | `items[5]` | installed farm goods (5 ids) |
| 0x20 | 4 | `activity` | current activity id |
| 0x24 | 4 | `xpTimer` | float |
| 0x28 | 4 | `trainGainTimer` | float |
| 0x2C | 4 | `trainTimer` | float |
| 0x30 | 4 | `trainActive` | |
| 0x34 | 4 | `trainIntensity` | |
| 0x38 | 4 | `developTimer` | float |
| 0x3C | 4 | `developValue` | |
| 0x40 | 4 | `developActive` | |
| 0x44 | 4 | `developCourse` | |
| 0x48 | 28 | `developPointTable[7]` | |
| 0x64 | 4 | `developItem` | |
| 0x68 | 4 | `developAmount` | |
| 0x6C | 4 | `investigateTimer` | float |
| 0x70 | 4 | `investigateValue` | |
| 0x74 | 4 | `investigateActive` | |
| 0x78 | 28 | `investigatePointTable[7]` | |
| 0x94 | 4 | `investigateItem` | |
| 0x98 | 4 | `investigateAmount` | |
| 0x9C | 12 | `unk1..3` | |

Farm **residents** are not referenced from the island struct: they are `farm[i][j]` records
(5 × 10 × 0x244, base CS `0x35954`, HM `0x970F4`). The per-Digimon `leaderOfFarm` field
(record +0x232) marks the leader. The reference editor has **no** farm support (all farm code is
`//TODO`), so this section is [CITED] from the PC structs only.

---

## 10. Record / progress tables outside the story blocks

| what | where | shape |
|---|---|---|
| story & achievement flags | 0x00004, `u32[626]` | bitfield: `flags[i>>5] & (1<<(i&31))` (`GameContext.h:54-70`) |
| second flag workspace | 0x0164C, `u32[100]` | |
| **Field Guide** (seen/defeated) | 0x009CC, `SeenData[400]` × 8 B | `{u32 entryId; u16 seenState; u16 pad}` — state values: `0 Not Seen, 1 Seen, 2 Obtained, 3 Convertible, 4 ?, 5 ?` (EdiZon list, `Configs_…json` item "Option (Both Version)" at 0x9D0); the Python cheats write `3` for every entry (`analogman:243-247` — they write a `u32` at `0x9CC + 4 + 8i`, i.e. `seenState = 3`, pad = 0) |
| **scan rates** (per game) | story+0x00000, `ScanData[400]` × 4 B | `{u16 speciesId; u16 scanrate}`; 0…200 (cheat sets 200) |
| PvP header | 0x019DC, 0xAC | |
| PvP teams | 0x01A88, 6 × (0x2C + 11 × 0x240) | name[40] + party[11] of the same 0x240 records |
| learned "hacking" skills | story+0x40C40, `LearnedSkill[30]` × 12 B | `{bool enabled; u8; u16; u32 skillId; u32}` |

---

## 11. Text / name encoding

* Digimon names: `char[72]` at record+0x20, **ASCII, NUL-terminated / zero-padded**.
  The reference editor round-trips them with `Encoding.ASCII` (`MainEditor.cs:94-96, 3287-3295`).
  It only reads 17 bytes, so names longer than 16 characters would be truncated by *that* tool —
  the app can safely use all 72 bytes.
* Player name: `char[40]` at player+0x04, same encoding (editor reads 7/8 bytes).
* Inventory/digiline strings (`int8_t string[80]`, `string2[152]`, `clothModelName[8]`) are
  written by the game; no source decodes them.
* **No glyph table is needed** for latin text. Japanese text support is unverified — the game
  ships fonts inside its own archives, not the save, and no source in this directory documents a
  save-side text codec. **[GUESS]** non-ASCII names are stored in the game's own single/double
  byte text encoding; do not attempt them.

---

## 12. Species & skill tables

* `species.json` (this directory): **366 entries**, `id` 0–912 plus `65535`, extracted from
  `csee-switch-editor/Resources/ID Alphabetized.txt` (one table, **shared by CS and HM** — the
  editor uses it for both games, `MainEditor.cs:28, 6992-7031`).
  Shape: `{ "source": …, "source_repo": …, "games": …, "encoding": …, "count": 366,
  "species": [ { "id": 50, "name": "Agumon" }, … ] }` — read the `species` array.
  * `0` = `(None)`, `65535` = `(Empty)`.
  * The ids are **not** contiguous: 548 ids in 1…912 are absent because the editor only lists
    obtainable Digimon. A "full" id table would have to come from the game archive's
    `digimon_para`-style tables, which are outside these repositories (see `STATUS.md`).
  * `(DLC)` suffixes in the source names are preserved.
* `skills.json`: **937 entries** from `Resources/Skills.txt` (same `id:name` format), used for
  `move[]`, `learnedMoves[]`, `overflowMoves[]`.
* Other tables in the same folder, same format, not extracted here (not needed for save I/O but
  needed for a full editor UI): `Equipment.txt` (105), `Support Skills.txt` (118),
  `Accessories.txt` (63), `Items.txt` (1199, ids unpadded).

Table provenance/licensing: the tables are game data shipped inside a third-party editor
repository that has **no licence file** (only a credits README). Treat the ids/names as factual
game data, keep the attribution line in `species.json`, and keep them out of any paid bundle if
in doubt.

---

## 13. EXP curve and stat growth

**Resolved from the retail PC data (2026-12-04).** The tables were unpacked from
`DSDB.steam.mvgl` with MVGLTools (`data/digimon_farm_para.mbe`, `data/digimon_common_para.mbe`,
`data/lvup_para.mbe`, `data/experience_table.mbe`) and exported by
`tools/extract_game_tables.py` into `game-save-core/src/main/resources/com/tamerslab/gamesave/cyber_sleuth_stats.json`
(see the script for the exact output path). The formula was then validated against every
default-named owned record of a real PC save.

* Per species (`digimon_farm_para`): the six stored base stats (HP/SP/ATK/DEF/INT/SPD, all
  multiples of 100), `growthType` (1…11, indexes `lvup_para`), `levelCurve` (indexes
  `experience_table`), `maxLevel` (stage cap: 5/9/15/25/40/…), `memoryUse`.
* Per growth type (`lvup_para`): the six stat gains "after 100 level ups".
* Seven ranked EXP curves (`experience_table`, ids 1–5,7,8): EXP thresholds for levels 1…99.
* Recovered created-at-level rule, with integer division:

      stored = table_base / 100 + growth * (level - 1) / 100

  and the save's display conventions: `baseHP` stores displayed HP ÷ 10 (so displayed HP =
  `stored * 10`), every other displayed stat is 1:1. Personality growth rates do **not** appear in
  the stored base fields of retail records.
* Trained bonuses are displayed on top of the stored base fields: maximum HP =
  `(baseHP + trainedHP / 100) * 10`; other displayed stats = `base + trained / 100`.
* `exp` and `level` are still stored independently: the record keeps its stored level and EXP; a
  writer should set EXP to the threshold of the written level. The game shows the stored values.

---

## 14. Capacities and placement rules

| container | capacity | record size | base (CS) | base (HM switch / PC) |
|---|---|---|---|---|
| party (active + reserve) | **11** | 0x240 | 0x3CA9C | 0x9E23C / 0x9E22C |
| DigiBank storage | **300** | 0x240 | 0xB650 | 0x6CDF0 / 0x6CDE0 |
| DigiFarm residents | **5 islands × 10 = 50** | 0x244 | 0x35954 | 0x970F4 / 0x970E4 |
| story guests | **2** | 0x240 | 0x3E35C | 0x9FAFC / 0x9FAEC |
| PvP teams | 6 boxes × 11 | 0x240 | 0x1A88+ | n/a (header, not per game) |
| inventory | 2000 (+100+100) | 24 | 0x3EB30 | 0xA02D0 / 0xA02C0 |

* The reference editor only exposes **party[0..2]** (3 tabs) — but the array is 11 long, and
  slots 3…10 are ordinary records, so the app can expose all 11.
* Placement rules found in the source: the game copies the whole arrays verbatim
  (`CoSave.cpp:267-291`); there is no compaction, no ordering, no "slot must be contiguous"
  requirement. Empty slots are simply `isFilled = 0`.
* `bankSize` (story+0x2A940) is the unlocked bank capacity, not the filled count (see 6.3);
  insertion must stay below it and must not rewrite it.

---

## 15. Read / write protocol

### 15.1 Read

1. Get the bytes + display name (SAF `OpenDocument`).
2. Decrypt if it is a PC file:
   * `len == 843568` (0xCDF30) → PC → decrypt with `@Lilimon` (key from the file *name*, but for
     a one-off the length is a reliable discriminator).
   * `len == 843600` (0xCDF50) → Switch → plaintext, do **not** decrypt.
   * other lengths: if `len % 16 == 0`, try decrypting and accept if the first `u32` (version)
     is small (≤ 0x100) **and** a structural sanity check passes (e.g. at least one of
     `party/bank/farm` records has `isFilled ∈ {0,1}` and a `digimonId` that exists in
     `species.json`); otherwise reject with "not a Cyber Sleuth save".
3. Derive the platform layout from the length: `storyStride = 0x617A0` (Switch) / `0x61790` (PC),
   `hmBase = 0xB010 + storyStride`.
4. Parse `party[11]`, `bank[300]`, `farm[5][10]`, `guest[2]`, `player`, `inventoryBag[2000]`
   with the tables above.

### 15.2 Write

1. Modify the **decrypted** buffer in place, at the offsets above. Never change its length.
2. Re-encrypt only for PC, with the *same* key (`@Lilimon` for `000N.bin`).
3. Write the whole buffer back to the same URI (`ContentResolver.openOutputStream(uri, "rwt")`,
   which truncates). Write to a temp file inside `cacheDir` first and only then copy, so a
   crash cannot leave a half-written save.
4. Nothing to re-seal: **no checksum, no hash, no counter, no readback flag** exists in either
   platform's format (see 3.1, 10). The reference Python cheats write raw bytes and work
   (`refs/analogman/DigimonSaveEditor.py:155-171`); the C# editor does
   `BinaryWriter.Write` at absolute offsets and nothing else (`MainEditor.cs:3275-6990`).
5. Keep `slot_XXXX.bin` untouched: it embeds the main save's length as 6 ASCII digits
   (Switch `"843600"`, PC `"843568"` — see 2.1/`giowgist/...py:99-101, 258-269`). Because the
   app never changes the length, the slot file stays valid.

### 15.3 Pitfalls found in the reference implementations (do not copy)

| pitfall | where | what to do instead |
|---|---|---|
| nickname padded to **19** bytes although the field read is 17 and the struct field is 72 | `MainEditor.cs:3287-3301` | write exactly into `name[72]`, zero-fill the remainder |
| `short` writes into `u32` fields (species, element, type, stage, personality, support, HP/SP) | `MainEditor.cs:3283-3411` | write the declared width |
| party slot existence never written → cannot create/delete | `MainEditor.cs` (`getData` checks +0x00, `setData` never writes it) | write `isFilled` yourself |
| the converter's "version" replacement searches for the ASCII string `"19, 84"` and **pads the file by an amount derived from that search** | `giowgist/...py:98-101, 236-273` | ignore that logic entirely; it is unrelated to reading/writing a save (and looks broken — the pattern is the literal text `19, 84`) |
| hero-name field length differs CS 7 / HM 8 in the editor | `MainEditor.cs:1651, 3248` | use the struct's `char[40]`, NUL-terminated |

---

## 16. Android implementation checklist

* **No streaming needed**: 843 600 bytes fits comfortably in a `ByteArray`; the two cipher passes
  are O(n) with no allocations.
* Validate length **first** (it selects platform *and* key); then run the structural checks.
* Expose CS and HM as two tabs/roots of the same parsed file (block bases `0xB010`, `0x6C7B0` or
  `0x6C7A0`). "Which game is this?" is not a property of the file — both blocks always exist.
  To decide whether HM has been started, check the HM block's `player.name` / `bankSize` /
  `seenData` for non-zero content **[GUESS]**.
* Writing: only touch `party[]`, `bank[]`, `farm[][]`, `guest[]`, `inventoryBag[]`, and
  `PlayerData` fields below +0x8C. Do not touch `quest*`, `digiline*`, `flags`, `seenData`
  unless you implement their semantics.
* Keep a `.bak` copy: the reference tools all back up before writing
  (`refs/analogman/DigimonSaveEditor.py:217-222`); a good default for the app too.
* Refuse to write when: length is unexpected, the file did not decrypt sensibly, or the user is
  editing a PC file whose key name (`000N.bin`) is not derivable from the picked file name
  (then ask which file it is).

---

## 17. Reference map (facts → source)

| fact | source |
|---|---|
| HM block = CS block + 0x617A0 | `csee-switch-editor/MainEditor.cs:34` |
| CS party base 0x3CA9C, stride 0x240 (slot2 0x3CCDC, slot3 0x3CF1C) | `MainEditor.cs:84, 2197, 2713` |
| record field offsets (species/name/stage/type/element/personality/support) | `MainEditor.cs:84-116` |
| stat block offsets and HP ×10 / bonus ÷100 scaling | `MainEditor.cs:120-223, 3353-3357` |
| skill slot encoding (`kind` 0/1, `0xFFFFFFFF` = empty) | `MainEditor.cs:249-260, 3433-3441` |
| learned-skill table (20 × 8 B) | `MainEditor.cs:327-596` |
| player sex/name/money/rank/points offsets | `MainEditor.cs:1650-1671`, `refs/analogman/DigimonSaveEditor.py:23-33` |
| HM player block = CS + 0x617A0 | `MainEditor.cs:3247-3264` |
| stage / type / element / personality / gender enums | `MainEditor.cs:7032-7305, 7496-7530` |
| rank thresholds 0…50000 | `MainEditor.cs:10272+` |
| species/skill item tables & id format | `csee-switch-editor/Resources/*.txt`, `MainEditor.cs:28-33, 6992-7031` |
| inventory base + 2000×24 B + 0x3F800001 filled marker + categories | `refs/analogman/DigimonSaveEditor.py:16-18, 37-38, 95` |
| Field Guide table at 0x9CC | `refs/analogman/DigimonSaveEditor.py:243-247` |
| **PC structs**: Savegame / StorySave / BankSaveEntry / FarmSaveEntry | `refs/modloader/include/dscs/Savegame.h:16-97` |
| `Digimon` = 0x234, `BankSaveEntry` = 0x240 (by construction), `ScanData` = 4, `DigimonContext` | `refs/modloader/include/dscs/GameContext/DigimonContext.h:22-81, 119-124` |
| `PlayerData` = 0x2D0, `LearnedSkill` = 0xC | `refs/modloader/include/dscs/GameContext/Player.h:17-99, 107-109` |
| `InventoryItem` = 24 B | `refs/modloader/include/dscs/GameContext/Inventory.h:8-18` |
| `DigiFarmEntry` = 0xA8, `DigiFarmData` = 0x354 | `refs/modloader/include/dscs/GameContext/DigiFarm.h:7-60` |
| `quest_para_sub1/2/3`, `DigilineEntry(2)` sizes | `.../Quest.h:10-29`, `.../Digiline.h:12-50` |
| `SeenData` = 8 B, flag bitfield ops | `.../GameContext.h:21-70` |
| file = struct (`memcpy`), save file name, save dir, version 0x13 | `refs/modloader/src/CoSave.cpp:194-244, 397-403` |
| slot file = `int32[194] + time_t` = 784 B, keys `@Tokomon` / `@Lilimon` | `refs/modloader/src/CoSave.cpp:208-244` |
| obfuscation algorithm + key derivation + constants | `dscstools/MVGLTools/SaveFile.cpp:18-240` |
| key by file name (`@Lilimon`/`@Tokomon`/`@Dagomon`) | `dscstools/MVGLTools/SaveFile.cpp:18-45` |
| CLI save encrypt/decrypt | `dscstools/README.md:103`, `dscstools/MVGLToolsCLI/main.cpp:576-581` |
| Switch→PC conversion, 4+4 removed words, size strings `"843600"→"843568"` | `giowgist/digimon_cyber_sleuth_switch_to_pc_save_converter.py:86-101, 236-273` |
| PC save folder | Steam thread `app/1042550/discussions/0/3033725235494495997` (answer by Syd Montague) |
| Switch title id `010014E00DB56000`, save folder `savedata`, `000\d+.bin`, Field-Guide states, money/party-memory/scan/field-guide addresses | `edizon/Configs_010014E00DB56000.json`, `edizon/Scripts_digimon.py` (Ukee) |

---

## 18. Confidence summary

| claim | confidence |
|---|---|
| PC size 843 568 B, Switch 843 600 B, block strides 0x61790/0x617A0 | high — struct arithmetic + three independent editor offset sets + the two size strings in `slot_*.bin` |
| Savegame/StorySave/Digimon/PlayerData/Inventory/DigiFarm layouts | high (PC build, `static_assert`-pinned, nine absolute anchors reproduced) |
| Switch absolute offsets for party/bank/farm/inventory/player | high (two independent Switch sources agree with the PC structs) |
| obfuscation algorithm + keys | high (the game's own routine, ported and round-trip tested) |
| `slot_*.bin` = 784 B and stores the main save length as 6 ASCII digits | medium-high (size from the PC struct; the length-string interpretation is inferred from two exact numeric matches) |
| exact location of the 16 extra Switch bytes inside `PlayerData` | medium (only the converter gist lists them) |
| `isFilled`/`bankSize`/`uniqueId` write semantics (create/delete a Digimon) | low — **GUESS**, needs a real save |
| Switch title id `010014E00DB56000` and `savedata` folder | high (EdiZon config file name + body), region caveat noted |
| Japanese text encoding | unknown |

---

## 19. Retail-data extraction and real-save validation (2026-12-04)

The reversible format is now backed by the game's own parameter tables and a real save:

* Data: `DSDB.steam.mvgl -> data/{digimon_farm_para,digimon_common_para,lvup_para,experience_table}.mbe`
  unpacked with MVGLTools (`tools/`), converted by `tools/extract_game_tables.py` and shipped as
  `game-save-core/src/main/resources/com/tamerslab/gamesave/cyber_sleuth_stats.json`
  (375 playable species). Names still come from the community names table (366 obtainable).
* Validation save: a legitimate PC `0000.bin` (843,568 B) under the user's local
  `Saved/SaveGames/<SteamID>/`. It showed SS `version = 19`, 39 `isFilled` records
  (7 party + 23 bank + 1 HM party + …), `bankSize = 125` (CS) / 50 (HM), `currentHP` 1:1 display,
  trained bonuses (e.g. Angewomon trainedDEF 5600 → displayed DEF 120), EXP inside the curve band
  of the stored level, and the created-at-level formula above on every default-named record.
* Core tests: `CyberSleuthGameDataTest` (tables/formula/factory) and
  `CyberSleuthRealSaveValidationTest` (opt-in via `CS_SAVE_DIR`; byte-exact PC decrypt/encrypt,
  table-vs-save stats/EXP validation, editor remove/insert and byte-exact undo).
* Still unverified: in-game acceptance of a **new** record or a delete (the reference editor never
  creates/deletes; validating that needs a disposable save booted in the game). The writer remains
  experimental there.
