# Digimon Story: Time Stranger — save format & implementation spec (PC + Nintendo Switch)

Status: research complete for the read path and for single-record insert on PC; Switch container
verified from the converter source only (no Switch save sample was available). The reader, the
PC/Switch container codec, the shipped stat/EXP tables and the editor were later validated against
seven real PC saves (STATUS �10).
Every non-obvious claim below carries a source reference; hypotheses are marked **GUESS**.

Audience: the engineer maintaining the native Android save reader/writer (Kotlin) in
`com.tamerslab.gamesave` (`TimeStrangerSaveReader.kt` / `TimeStrangerSaveEditor.kt`).

---

## 0. Provenance

| Item | Value |
|---|---|
| Editor repo | `https://github.com/DotingDavid/DSTS-Save-Editor` |
| Editor commit read | `9447d574129d2d5d782e82447e4885b935afc909` ("Bump version to 1.2.0", 2026-04-08) |
| Editor local clone | `analysis/time-stranger/DSTS-Save-Editor/` (gitignored) |
| Converter repo | `https://github.com/TyohDev/Digimon-Story-Time-Stranger-Save-Converter` |
| Converter commit read | `ec418712266d797fbf871eca1cbf1d44c47f9a5c` ("Fix game title in README", 2026-07-15) |
| Converter local clone | `analysis/time-stranger/Digimon-Story-Time-Stranger-Save-Converter/` (complete clone, MIT licence, includes `node_modules/`); `analysis/time-stranger/raw-converter/` holds the same 8 tracked source files fetched via HTTPS (identical modulo CRLF) |
| Species/stats database | `analysis/time-stranger/DSTS-Save-Editor/data/anamnesis.db` (SQLite, 32 MB, committed in the editor repo) |
| Extracted tables | `analysis/time-stranger/species.json`, `species_meta.json`, `curves.json` (older DB-derived research files) |
| Shipped tables (v2) | retail PC game archives: `digimon_status` + `digimon_status_dlc01/02/03/06/17` + `digimon_growth` + `experience_table`, exported to `game-save-core/src/main/resources/com/tamerslab/gamesave/time_stranger_data.json` by `analysis/time-stranger/tools/extract_game_tables.py` |
| Existing app reader | `game-save-core/src/main/kotlin/com/tamerslab/gamesave/TimeStrangerSaveReader.kt` + `TimeStrangerWrite.kt` |

Note on the converter clone: the repository commits its whole `node_modules/` (~thousands of
files), so `git clone` is slow; the clone nevertheless completed and contains every tracked file.
The complete non-`node_modules` content is `main.js`, `preload.js`, `renderer.js`, `index.html`,
`style.css`, `package.json`, `package-lock.json`, `README.md`, `LICENSE`, `.gitignore` — all read.
Runtime dependencies used by the format code are `lz4` (JS) and `adm-zip` (both vendored in
`node_modules/`); neither contains format logic, so no dependency source needed review.

---

## 1. Container summary (the two file shapes)

Both platforms store the **same decrypted save image**; only the container differs.

| | PC (Steam) | Nintendo Switch |
|---|---|---|
| File on disk | `NNNN.bin`, `slot_NNNN.bin`, `sysdata_dx11.bin` | `NNNN.bin`, `slot_NNNN.bin` (inside a JKSV backup) |
| Main-save size | **3,098,176 bytes** fixed (`0x2F4640`) | **1024 + N bytes**, N = LZ4 block length (variable) |
| Bytes 0x000–0x3FF | AES-128-ECB ciphertext of the 1024-byte header | **plaintext** 1024-byte header |
| Bytes 0x400… | AES-128-ECB ciphertext of the 3,097,152-byte payload | raw **LZ4 block** of the 3,097,152-byte payload |
| Decompressed payload | — | exactly **3,097,152 bytes** (`0x2F4240`) |
| Byte order | little-endian everywhere | little-endian everywhere |
| Alignment | whole file is 16-byte aligned, size % 16 == 0 | no alignment requirement; header is 0x400 aligned by construction |

`3,098,176 = 1024 + 3,097,152` and `3,098,176 / 16 = 193,636`, so AES-ECB needs no padding.
(`save_crypto.py:9-27`, `save_layout.py:18-20`, converter `main.js:8`, `main.js:97-137`)

The payload size is also stated inside the header itself (field 1 = `3097152`), which is how the
existing Kotlin reader recognises the file (`TimeStrangerSaveReader.kt:32`, regex
`^[0-9]{1,3},\s*3097152,`).

**Pure re-container answer: yes.** The converter never remaps, renumbers or rewrites any field
between platforms — it only moves the same bytes between "AES" and "1024-byte header + LZ4 block".
Evidence: `main.js:97-114` (Switch→PC) takes `inputMain[0:1024]` as header verbatim, LZ4-decodes
`inputMain[1024:]`, concatenates, AES-encrypts; `main.js:116-138` (PC→Switch) does the exact inverse.

---

## 2. PC container: AES-128-ECB

```
key   = ASCII "3962776754555883"          (16 bytes)
        = hex 33 39 36 32 37 37 36 37 35 34 35 35 35 38 38 33
        = 33393632373736373534353535383833
mode  = AES/ECB/NoPadding, no IV, no padding
input = the whole 3,098,176-byte file
```

- decrypt: `plain = AES_ECB_decrypt(file)` → 3,098,176 bytes.
- encrypt: `file  = AES_ECB_encrypt(plain)`.
- Deterministic and symmetric: decrypt→encrypt reproduces the original file byte-for-byte
  (`game-save-core/FORMAT_RESEARCH.md:280-286` records `codec_roundtrip=verified`).
- Sources: `save_crypto.py:9-27`, `save_layout.py:18-20`, converter `main.js:8`,
  `TimeStrangerSaveReader.kt:16-19`.

Android: `Cipher.getInstance("AES/ECB/NoPadding")` with a `SecretKeySpec(key, "AES")` works as-is
on every API level; the file is 3 MB so a single `doFinal` is fine (≈5–15 ms on modern phones).

There is **no checksum, MAC, hash or signature** anywhere in the save. Digest sweeps found no
MD5/SHA-1/SHA-256/CRC32/Adler32 (`game-save-core/FORMAT_RESEARCH.md:299-301`). Both the editor
(`save_data.py:1689-1725`) and the converter simply re-encrypt after editing.

Separate, unrelated files in the PC save folder:

| File | Size | Format |
|---|---|---|
| `sysdata_dx11.bin` | 992 bytes | AES-128-ECB, same key; audio/brightness/controls settings (`save_layout.py:706-713`) |
| `slot_NNNN.bin` | 720 bytes | **plaintext**, load-screen metadata: `+0x000` slot label, `+0x040` player name, human-readable play time ("96Hours4Minutes") (`save_layout.py:696-704`) |

`slot_*.bin` is *not* encrypted on PC, and the converter copies it byte-for-byte in both
directions (`main.js:143-156`) — so it is effectively platform-neutral.

---

## 3. Switch container: plaintext header + LZ4 block

```
switch_file = header[0x000..0x3FF]  (1024 bytes, plaintext, identical to the PC plaintext header)
            || lz4_block(payload)   (payload = 3,097,152 bytes = plaintext[0x400..0x2F463F])
```

- Decode: `payload = LZ4_decompressBlock(switch_file[1024:], 3097152)`, then
  `plain = switch_file[0:1024] || payload` → feed straight into the existing PC reader.
- Encode: `switch_file = plain[0:1024] || LZ4_compressBlock(plain[1024:])`.
- The block is a **raw LZ4 block** (`lz4.decodeBlock` / `lz4.encodeBlockHC` in the converter,
  `main.js:102` and `main.js:128`), *not* an LZ4 frame: no `0x184D2204` magic, no frame header,
  no content-size field, no checksums. The decompressed length is implicit (the caller must know
  3,097,152 and pass that buffer).
- Compressed length is whatever the compressor produced; the game tolerates any valid block
  (**GUESS** — untested, see §4 risk note). Compression level does not affect validity; the
  reference converter uses the high-compression encoder.
- Evidence: converter `main.js:97-137`. Confidence: **medium-high** — the Switch→PC direction is
  the author's working path; PC→Switch is explicitly labelled *untested* in the repo README
  ("PC to Switch save conversion is untested because not all DLC has been released for the Switch
  version", `README.md:8-9`).

Android implementation options:
1. `org.lz4:lz4-java:1.8.0` (Apache-2.0, pure-Java fallback, no NDK):
   `LZ4Factory.safeInstance().safeDecompressor().decompress(src, srcOff, srcLen, dst, 0, 3097152)`
   and `LZ4Factory.safeInstance().highCompressor().compress(...)`.
   **Trap:** do *not* use `LZ4BlockInputStream` / `LZ4BlockOutputStream` — they use lz4-java's own
   length-prefixed framing, not the raw block the game expects.
2. ~60 lines of hand-written LZ4 block decode/encode (the block format is trivial: token byte →
   literal length / match length with 0xFF extension bytes, 2-byte LE match offset).

---

## 4. PC ↔ Switch conversion (exact algorithm)

### 4.1 Switch → PC (`main.js:97-114`)

```
in   = switch file (any name NNNN.bin)
hdr  = in[0 .. 1023]
body = in[1024 ..]
pay  = alloc(3097152); n = lz4_decode_block(body, pay)
     if n != 3097152 -> warn (converter only warns, does not abort)
out  = aes_ecb_encrypt(hdr || pay)                 // 3,098,176 bytes
write out as NNNN.bin
slot_NNNN.bin -> copy verbatim
```

### 4.2 PC → Switch (`main.js:116-140`)

```
in   = NNNN.bin (3,098,176 bytes)
plain= aes_ecb_decrypt(in)                          // 3,098,176 bytes
hdr  = plain[0 .. 1023]
pay  = plain[1024 ..]
cmp  = lz4_encode_block_hc(pay)                     // raw block
out  = hdr || cmp
replace entry "…/NNNN.bin" (or "NNNN.bin") inside the user-supplied JKSV ZIP template,
else add "savedata/NNNN.bin"
slot_NNNN.bin -> replace/add verbatim
write zip as DSTS_Switch_Converted.zip
```

### 4.3 What the converter validates (i.e. what it does *not*)

- It **only** checks that the input/output folders exist and that a template ZIP was supplied for
  PC→Switch (`main.js:63-67`).
- It processes every file matching `^\d{4}\.bin$` and `^slot_\d{4}\.bin$` (`main.js:73-75`);
  it silently skips anything else.
- It does **not** validate the AES round-trip, the header, the payload size before compressing,
  or the identity of the decompressed payload beyond one `console.warn` (`main.js:104-106`).
- It requires the original Switch ZIP as a template because it cannot synthesise the rest of the
  JKSV archive (other files/metadata) — so a "pure file" conversion must keep everything else.

**Implication for the Android app:** implement strict validation the converter lacks:
1. header regex `^[0-9]{1,3},\s*3097152,` on bytes 0..0x7F;
2. decode round-trip (encrypt(decrypt(x)) == x for PC; compress→decompress length == 3,097,152);
3. post-write readback through the same reader (name/level/species of the edited record).

**Risk to surface in UI (GUESS):** a save created on a platform that owns DLC content the other
platform lacks may still load-fail; the converter author documented this for PC→Switch. Also
unverified: whether the Switch build accepts any LZ4 block or expects a particular compressor
output size (no evidence either way; the decoder cannot care, since LZ4 blocks are self-describing
except for total length).

### 4.4 Streaming note

The payload is 3,097,152 bytes and fully incompressible-to-bounded, so in-memory conversion needs
≈ 3.1 MB + 3.1 MB + compressed buffer ≈ 8–9 MB peak. Fine for modern Android; still do it off the
main thread and reuse buffers.

---

## 5. Header block, plaintext offsets 0x000–0x3FF

The header is an ASCII CSV line, NUL-padded; the rest of the 1024 bytes is zero.

```
0x000: "5, 3097152, 176, 0, Dan , 339499.831890, 300, 109,
        { 716, 365, 220 }, {30, 28, 26 }, 0, 2026, 3, 17, 21, 56, 1, {135214}"
```

| field | meaning | notes |
|---|---|---|
| 0 | save version / slot id | observed `5` |
| 1 | payload size | always `3097152` — the magic the readers key on |
| 2 | unknown | `176` |
| 3 | unknown | `0` |
| 4 | player name | `" Dan "` — spaces around the name are part of the game's format |
| 5 | play time (seconds, float) | e.g. `339499.831890` |
| 6 | unknown / capacity | `300`, constant across saves |
| 7 | digimon seen count | `109` |
| 8 | party ABI/talent values | `{ 716, 365, 220 }` — mirrors `+0x104` of party records |
| 9 | party levels | `{30, 28, 26 }` |
| 10 | unknown | `0` |
| 11–15 | save date/time | year, month, day, hour, minute |
| 16 | unknown | `1` (difficulty / NG+?) |
| 17 | unknown | `{135214}` — constant across all saves, mirrored at `0x201D3C` |

Sources: `save_layout.py:89-115` (field table), `save_layout.py:35-40` (regions),
`save_data.py:1520-1546` (`write_player_name` rewrites field 4 and keeps the header length),
`save_data.py:538-556` (reads player name = field 4).

Writer caution: the editor re-emits the header with `errors='replace'` when the player name is
changed (`save_data.py:1539`), so non-ASCII player names can corrupt it. An Android writer should
either leave the header untouched (recommended for Digimon edits) or re-encode it as UTF-8 and
re-pad to the same length.

---

## 6. Global region map (offsets into the decrypted image)

Party/bank/farm and everything else lives in the same decrypted image on both platforms, so this
map applies to PC **and** Switch after decoding.

| Region | Start | End | Notes |
|---|---|---|---|
| header | 0x000000 | 0x000100 | ASCII CSV |
| header padding | 0x000100 | 0x000400 | zeros |
| Digimon bitmask | 0x000400 | 0x000600 | 311 "seen" bits |
| extended bitmask | 0x000600 | 0x000900 | 378 more bits (items/skills/quests) |
| battle count | 0x000900 | 0x000904 | u32 encounter counter |
| **free padding** | 0x000904 | 0x001000 | 1788 bytes the game never reads/writes (editor writes its `ANAMNESIS|uuid` watermark here) |
| **party + bank roster** | 0x001000 | 0x053000 | stride 0x150, ≈999 slots |
| **farm roster** | 0x053000 | 0x05C000 | stride 0x158, 107 slots |
| special roster header | 0x05C000 | 0x05C100 | story flags; Aegiochusmon entry at 0x05C0C8 |
| scan table | 0x05C100 | 0x05CA20 | 583 × (i16 digi_id, i16 scan_pct), first 130 rows garbage |
| party history | 0x061140 | 0x061800 | 44 × 4 × i32 snapshots |
| quest completion | 0x061800 | 0x06E300 | stride 0x40, sentinel 0xFFFFFFFF |
| inventory | 0x06E300 | 0x070A00 | 1500 × 24 bytes |
| crafting history | 0x070000 | 0x078000 | `GIM`-delimited groups |
| discovery table | 0x078000 | 0x079900 | 432 × (flag, id) |
| encounter catalog | 0x080000 | 0x09C000 | static |
| agent info base | 0x0FDE80 | 0x0FE080 | name +0x10, money +0x58, TP +0x5C/+0x60, rank +0x64 |
| game state | 0x0FE080 | 0x106000 | scene ids, spawn, skills |
| field guide | 0x200000 | 0x210000 | 1394 × (id, seen) |
| dialogue cache | 0x223000 | 0x2F3000 | NPC text |

(`save_layout.py:33-79`, plus `save_data.py:1405-1441` for inventory and `save_data.py:1372-1401`
for the scan table.)

For a Digimon reader/writer only the three bold rows matter; everything else must be preserved
byte-exactly.

---

## 7. Roster regions, traversal and slot semantics

### 7.1 Party + bank (0x001000–0x053000, stride 0x150)

- 999 usable stride slots (`(0x053000-0x001000)/0x150 = 999.05`); a record never crosses 0x053000.
- **Slots 0 and 1 are sentinels** (no valid species/name) — both implementations skip them.
- **Slots 2–7 are the six party positions** (`PARTY_SLOTS = 8` = 2 sentinels + 6 party).
  The party flag inside the record (`R+0x120`) is 1 for party members and 0 for box/farm.
- **Slot 8 onwards is the bank/box**, stored as a *compacting array*: active records occupy a
  contiguous prefix, then the first record with `active_flag == 0` marks the boundary, then a
  contiguous stale tail, then zeroed slots to the region end.
- The two implementations differ on what they do at that boundary — see §18 (important).

Sources: `save_data.py:775-818` (`read_roster` party/box), `save_layout.py:43-46`,
`TimeStrangerSaveReader.kt:40-57`, `game-save-core/FORMAT_RESEARCH.md:112-125`.

### 7.2 Farm (0x053000–0x05C000, stride 0x158)

- 107 slots (`(0x05C000-0x053000)/0x158 = 107.16`).
- Empty pre-allocated slots at the start (`active=0`, `db_id=0`), then a sentinel (`active=1`,
  `db_id=0`), then real entries, then the inactive tail (`save_data.py:820-841`).
- A farm record's position on the island is stored at `R+0x14C` (`farm_slot_index`, 1-based).
- Farm records are **training** records: they carry the training timer/status/set id and the
  7 farm-training stats; a farm Digimon is a real roster member that is "on the farm".

Sources: `save_layout.py:636-693`, `save_data.py:845-960` (`_parse_entry` farm branch).

### 7.3 Record base convention used below

Let **R** = the record base = the offset of the species id (`db_id`). Then:

- name field  = `R + 0x04` (the editor calls this `name_off` / "offset")
- record size = stride: `R .. R+0x14F` (main), `R .. R+0x157` (farm)

The editor's field table is expressed relative to the *name*; this document gives both columns so
there is no ambiguity. `N = R + 0x04`, `R = N − 0x04`.

> **Important correction.** The editor documents a `next_db_id` "forward linked list pointer" at
> `N+0x14C` (main) / `N+0x154` (farm). Those offsets are exactly `R+0x150` / `R+0x158`, i.e. the
> **first 4 bytes of the next record**, which are the next record's species id. The field is not a
> stored pointer at all; it is the next record's `db_id` seen across the stride boundary. This also
> explains why the corpus found "2 active records whose pointer contains non-species values"
> (`game-save-core/FORMAT_RESEARCH.md:96-99`): those are followed by stale/empty slots. Practical
> consequence for writers: **copy exactly one stride, never 0x154 bytes**, and never "fix" a
> `next_db_id` — you would be overwriting the neighbouring record.
> (`save_data.py:1188-1192` copies 0x154 bytes and `save_data.py:1212` zeroes `dest+0x14C`, which
> writes into the next record's `db_id`; harmless only because the target is the inactive tail.)

---

## 8. Per-record field map (main roster, 0x150-byte record)

Types are little-endian. "R" = record base, "N" = name offset = R+0x04.

| R off | N off | size | type | field | required on create | notes |
|---|---|---|---|---|---|---|
| 0x000 | −0x04 | 4 | u32 | **species id** (`db_id`) | yes | 1..921 in the shipped DB |
| 0x004 | 0x000 | 32 | bytes | **stored name** (UTF-8, NUL terminated) | yes | see §10 |
| 0x024 | 0x020 | 64 | bytes | per-record padding | zeros | the game keeps it all-zero; the editor uses it for its UUID watermark |
| 0x064 | 0x060 | 4 | i32 | **level** | yes | 1..99 |
| 0x068 | 0x064 | 4 | u32 | **total EXP** | yes | cumulative; see §12 |
| 0x06C | 0x068 | 4 | u32 | previous-form EXP | 0 | EXP held before the last digivolution |
| 0x070 | 0x06C | 4 | i32 | **current HP** | yes | |
| 0x074 | 0x070 | 4 | i32 | **current SP** (the game's "MP") | yes | |
| 0x078 | 0x074 | 28 | 7 × i32 | **white stats** (growth): hp, sp, atk, def, int, spi, spd | yes | level-grown values |
| 0x094 | 0x090 | 28 | 7 × i32 | **farm training stats** (stored ×10) | 0 | divide by 10 for display |
| 0x0B0 | 0x0AC | 28 | 7 × i32 | **blue stats** (evolution/load-enhancement bonuses) | 0 | |
| 0x0CC | 0x0C8 | 1 | u8 | player-evolution counter | 0 | counts *player* digivolutions only |
| 0x0CD | 0x0C9 | 3 | — | zero | 0 | |
| 0x0D0 | 0x0CC | 1 | u8 | constant `2` in every record | 2 | editor notes "always 2" |
| 0x0D1 | 0x0CD | 1 | u8 | zero | 0 | |
| 0x0D2 | 0x0CE | 1 | u8 | **food preference** (0..5) | 0 | meat/fish/apple/carrot/banana/protein |
| 0x0D3 | 0x0CF | 1 | u8 | zero | 0 | |
| 0x0D4 | 0x0D0 | 8 | f64 | farm training timer | 0 | farm only |
| 0x0DC | 0x0D8 | 4 | u32 | training status | 0 | high byte 1 = in progress, low 24 bits = session count |
| 0x0E0 | 0x0DC | 4 | u32 | zero | 0 | |
| 0x0E4 | 0x0E0 | 4 | u32 | farm batch tick | 0 | same value for all farm Digimon |
| 0x0E8 | 0x0E4 | 4 | u32 | `14` on farm records | 0 | farm constant |
| 0x0EC | 0x0E8 | 4 | u32 | training set id | 0 | 0xFFFFFFFF = none |
| 0x0F0 | 0x0EC | 4 | u32 | **personality packed** | `id << 16` | high byte duplicates `R+0xF2` |
| 0x0F2 | 0x0EE | 1 | u8 | **personality id** (1..16) | yes | see §12.4 |
| 0x0F3 | 0x0EF | 1 | u8 | zero | 0 | |
| 0x0F4 | 0x0F0 | 4 | u32 | personality data 1 | `0x7F` on create | changes with personality skill |
| 0x0F8 | 0x0F4 | 4 | u32 | personality data 2 | 0 | |
| 0x0FC | 0x0F8 | 4 | u32 | **personality skill id** | 1 | 1..80 (`personality_skills` table) |
| 0x100 | 0x0FC | 4 | u32 | **talent accumulator** (hidden, per species unique) | max+1 | must be unique per species |
| 0x104 | 0x100 | 4 | i32 | **talent** (stored ×1000) | `max(level,50)*1000` | display = value/1000 |
| 0x108 | 0x104 | 4 | u32 | **species id copy** | yes | must equal `R+0x00`; the reader enforces it |
| 0x10C | 0x108 | 20 | 5 × u32 | **evolution history** (most recent first) | 0 | previous form ids |
| 0x120 | 0x11C | 4 | u32 | in-active-party flag | 0 | 1 = party member |
| 0x124 | 0x120 | 16 | 4 × (u16 skill, u16 0) | **attachment skills** | 0 | ids 30000..34999 (2000+ per `skill_names`) |
| 0x134 | 0x130 | 4 | 2 × u16 | **equipment** item ids | 0 | |
| 0x138 | 0x134 | 4 | f32 | friendship cap | 100.0 party / 0.0 box | |
| 0x13C | 0x138 | 4 | u32 | total transformations | 0 | includes de-digivolutions |
| 0x140 | 0x13C | 4 | f32 | **bond** (stored ×100) | 100.0 | display % = value/100 |
| 0x144 | 0x140 | 4 | u32 | **active flag** (1 = owned/valid) | 1 | the roster "compaction" bit |
| 0x148 | 0x144 | 4 | u32 | **roster index** (1..N) | next index | see §15 |
| 0x14C | 0x148 | 4 | u32 | **creation hash** (32-bit) | new random | identity evidence |
| 0x150 | 0x14C | 4 | u32 | *(next record's `db_id`)* | — | do not write, see §7.3 |

Sources: `save_layout.py:255-363` (authoritative field table with confidence/status per field),
`save_layout.py:365-431` (offset constants), `save_data.py:845-960` (parser reads every field
above), `save_data.py:964-1064` (per-field writers), `TimeStrangerSaveReader.kt:93-119` (subset).

**Task-brief cross-check.** The brief's "level +0x64" is `R+0x64` (i.e. `N+0x60`), "flags +0x144"
is `R+0x144` (`N+0x140`), while "name +4", "personality +0xEE", "identity +0x148/+0x150" are
`N`-relative. Both conventions are correct; they are simply mixed. The table above is consistent.

**There is no `aptitude` field** in Time Stranger (that is a Cyber Sleuth / World DS concept). The
closest progression knobs are `talent` (`R+0x104`, 0..200 after ÷1000) and `bond`
(`R+0x140`). Do not map "aptitude" onto a byte.

**There is no per-record local id** other than `roster_index` (`R+0x148`) and `creation_hash`
(`R+0x14C`), plus the per-species `talent accumulator` (`R+0x100`). The Kotlin reader's
`identityCandidate` = `creation_hash`.

**Learned skills are not stored in the record.** Only 4 attachment skills + 2 equipment slots +
the personality skill. Learned/available skills come from species data (`digimon_skills`).

---

## 9. Farm record (0x158) differences

Core fields `R+0x000 .. R+0x147` are identical to a main record. The extra 8 bytes are inserted
before the identity tail:

| farm R off | N off | main equivalent | field |
|---|---|---|---|
| 0x148 | 0x144 | roster index (unused, always 0 on farm) | — |
| 0x14C | 0x148 | **farm slot index** (1-based island position) | |
| 0x150 | 0x14C | 0 | padding (always 0) |
| 0x154 | 0x150 | **creation hash** | |
| 0x158 | 0x154 | *(next record's db_id)* | do not write |

Farm-empty detection used by the editor: if `creation_hash < 0x100` **and** `training_status == 0`
**and** `bond == 0`, the slot is treated as empty (`save_data.py:891-899`).

`FARM_EMPTY_SLOT_MARKER = 5000` appears at `R+0x058` on empty farm slots (`save_layout.py:729`).

---

## 10. Name / text codec

- 32-byte field at `R+0x04`; **UTF-8**, NUL terminated; the remainder of the window is *not*
  cleared by the game on rename (a longer previous name leaves residue after the terminator).
  Evidence: `game-save-core/FORMAT_RESEARCH.md:288-297` (controlled rename pair: "Gritaria" →
  "Kuzuhamon" left a trailing "a").
- Readers decode up to the first NUL (`save_data.py:683-688`, `TimeStrangerSaveReader.kt:102-107`).
- Writers should write `newName + 0x00` and leave the rest untouched to match native behaviour;
  the editor instead zeroes the whole 32-byte window (`save_data.py:997-1010`), which also loads
  fine but does not reproduce native output.
- Practical limits: ≤ 31 bytes including the terminator (the existing app writer allows 31 bytes,
  `TimeStrangerWrite.kt:21-31`). Japanese/Chinese/Korean names cost 3 bytes per glyph.
- No other text is needed for a Digimon editor; the header has the player name (§5).
- The record name is a **nickname-able display string**, not the species name. Default for a new
  Digimon is the species' English name from the DB (`save_data.py:1241`, `get_digimon_name`).
  A record whose name differs from any `localized_names` row is "nicknamed"
  (`save_data.py:917-921`).

---

## 11. Species table (`species.json`)

- Source: `anamnesis.db`, table `digimon` (`id`, `name`, `stage`, `attribute`, `type`,
  `growth_type`, `exp_curve`), 475 rows, ids **1..921 with 446 gaps** (ids are sparse; do not
  iterate 1..N blindly and do not assume contiguity).
- `species.json` = `[{"id": 50, "name": "Agumon"}, …]`, sorted by id, UTF-8, 475 entries.
- `species_meta.json` = the same rows plus `stage`, `stage_id`, `attribute`, `type`,
  `growth_type`, `exp_curve`, `base_stats`, `stats_lv99`, `known_names` (all 5 localised names from
  `localized_names`), and the id-space audit.
- `curves.json` = `exp_curves` (4 × 99), `growth_curves` (18 × 99 × 7), `personalities` (16),
  stat order.

**Does it match the PC reader's species id space? Yes.**
`TimeStrangerSaveReader.kt:98` requires `1 <= u32(record) <= 10000` and
`u32(name+0x104) == u32(record)`; every id in `species.json` satisfies both (max 921, all
`db_id` copies verified 100/100 by the editor, `save_layout.py:329`). The editor looks species up
by exactly `digimon.id` (`save_data.py:334-345`), i.e. the same number that sits at `R+0x00`.

Note: the shipped DB is a community datamine of the PC build; Switch and PC are the same game
build family, so the same ids apply (**GUESS** only insofar as DLC availability differs per
platform — an id that exists on PC may be absent/unreleased on Switch).

`species_meta.json` also flags `id_is_contiguous: false`, `gap_count: 446`, and lists the first 20
gaps, so a validator can distinguish "unknown species" from "corrupt record".

---

## 12. Progression formulas (needed to create a Digimon at a chosen level)

All three tables live in `anamnesis.db` and are mirrored into `curves.json`. **Correction
(2026-12-04):** the shipped app data now comes from the retail game archives instead of the
ANAMNESIS database. The growth and EXP curves are identical, but the DB was missing the newer
DLC species and had the wrong `exp_curve` for eight DLC forms (Omnimon Alter-B, Alter-S, MM,
Zwart Defeat and the four Bancho forms). See STATUS §10 and `extract_game_tables.py`.

### 12.1 EXP

`total EXP for level L` = `experience_curves[species.exp_curve][L]`, cumulative, row for level 1
is 0 (`save_data.py:380-392`, `save_data.py:1292-1294`).

| curve | L1 | L10 | L20 | L50 | L99 |
|---|---|---|---|---|---|
| 1 | 0 | 5,526 | 41,322 | 618,201 | 4,800,000 |
| 2 | 0 | 6,945 | 51,735 | 772,905 | 6,000,000 |
| 3 | 0 | 7,962 | 59,448 | 888,720 | 6,900,000 |
| 4 | 0 | 8,655 | 64,614 | 965,985 | 7,500,000 |

Curve assignment: curve 1 → 81 species, 2 → 230, 3 → 134, 4 → 30. The curve correlates with
evolution stage but is stored per species — read `digimon.exp_curve`, never derive it.
The editor's test asserts L99 = 7,500,000 for curve 4 (`tests/test_exp_and_growth.py:44-53`) and
that growth tables have 99 rows per curve (`tests/test_exp_and_growth.py:156-167`).

### 12.2 White (growth) stats

`growth_curves` stores **per-level increments**; the stored white stat is the cumulative sum:

```
white[i] = Σ growth_curves[species.growth_type][level=1..L][i]      // level 1 rows are all 0
```

`save_data.py:395-412` implements exactly this `SUM(...) WHERE level <= ?`.
Only 7 growth types are used by the 475 species: 1 (158), 4 (121), 7 (64), 10 (40), 13 (73),
14 (1), 16 (18) — but the table ships 18 curves.

### 12.3 Displayed stats

```
display[i] = base_stats[species][i] + white[i] + farm[i]/10 + blue[i]
             (then the game applies agent-boost / perfection / loyalty / equipment multipliers)
```

`save_data.py:879-884` computes `base + white + farm/10 + blue`; the multiplier layer is described
in `CLAUDE.md` ("Stat display: floor(stat × (1 + agent_boost% + perfection%)) + loyalty_flat +
equipment") and is **not** part of the record.

### 12.4 Personality

16 ids, stored as a byte at `R+0xF2` and duplicated in the high byte of the u32 at `R+0xF0`
(`personality_id << 16`). Names and the stats each one boosts:
`personalities` table (`id`, `name`, `category_id`, 7 bonus columns) and
`personality_effects` (`"A valiant heart boosts {fc7ATK} and {fc7SP} growth."`).
Ids 1–16 = Brave, Zealous, Daring, Reckless, Adoring, Devoted, Tolerant, Overprotective,
Compassionate, Sociable, Friendly, Opportunistic, Astute, Strategic, Enlightened, Sly
(`save_layout.py:599-604`). The editor always writes both the byte and the packed copy
(`save_data.py:969-976`) — do the same.

### 12.5 Level-change behaviour used by the editor (`ui/main_window.py:708-732`)

When a level is changed, the editor:
1. writes `R+0x64` = level;
2. writes `R+0x68` = `experience_curves[exp_curve][newLevel]` (exact threshold, not the old EXP);
3. adds `growth(gt,new) − growth(gt,old)` to each white stat, clamped at 0;
4. does **not** touch current HP/SP, blue stats, talent or bond.

That is the reference behaviour for an "edit level" feature. For *creating* a Digimon use §13.

---

## 13. Creating / inserting a Digimon (byte-exact recipe)

The only implementation that exists is `SaveFile.create_digimon` (`save_data.py:1219-1301`).
Its shape, plus the corrections from §7.3, gives this recipe.

### 13.1 Pick the destination slot

```
boundary = first slot index >= 8 in 0x001000..0x053000 with u32(R+0x144) == 0
           (this is exactly where both the editor's and the Kotlin reader's scan stops)
if none -> roster full (error)
```
The new record **overwrites** the stale record at the boundary and becomes the last active record,
so the active prefix stays contiguous — the shape the game itself writes
(`game-save-core/FORMAT_RESEARCH.md:112-125`). Never insert into the middle of the active prefix
and never append after the boundary without filling it.

For a farm Digimon there is no supported insert path in any source; the farm parser has its own
sentinel/empty-slot convention (`save_data.py:820-841`) and the Kotlin side refuses farm edits
(`TimeStrangerWrite.kt:43`). Treat farm insertion as out of scope.

### 13.2 Zero and fill one stride (do not touch byte R+0x150)

```
memset(R, 0, 0x150)                       // editor zeroes 0x154 - do not copy that bug
u32  R+0x000 = speciesId
u8[R+0x004]  = utf8(speciesEnglishName) + 0x00   // rest of the 32-byte window stays 0
u8   R+0x0D0 = 2                          // constant observed in every record
i32  R+0x064 = level
u32  R+0x068 = expForLevel(exp_curve, level)
i32  R+0x070 = base[0] + white[0]         // current HP = full HP
i32  R+0x074 = base[1] + white[1]         // current SP
i32[7] R+0x078..0x090 = white[0..6]       // cumulative growth sums
u32  R+0x0F0 = personalityId << 16
u8   R+0x0F2 = personalityId
u32  R+0x0F4 = 0x7F
u32  R+0x0FC = 1                          // default personality skill
u32  R+0x104 = max(level, 50) * 1000      // talent
u32  R+0x108 = speciesId                  // copy the reader validates
u32  R+0x120 = 0                          // not in party
u32  R+0x144 = 1                          // active flag
u32  R+0x148 = nextRosterIndex            // native shape; editor leaves 0 (see §15)
u32  R+0x14C = random(0x1000..0xFFFFFFFF) // creation hash
u32  R+0x100 = maxTalentAccForSpecies + 1 // uniqueness rule
f32  R+0x140 = 100.0                      // bond 100%
```
Everything else (blue stats, farm stats, evo history, equipment, attachment skills, training
fields) stays 0.

### 13.3 Worked example — "Lunamon, level 20, personality 5, in the box"

Species 2 (Lunamon): `growth_type = 4`, `exp_curve = 1`, `base_stats = [489, 368, 150, 160, 305, 275, 210]`.

```
growth(gt=4, L=20)          = [399, 304, 171, 152, 247, 171, 171]
exp(curve=1, L=20)          = 41322
white[0..6]                 = [399, 304, 171, 152, 247, 171, 171]
cur_hp = base[0]+white[0]   = 888
cur_sp = base[1]+white[1]   = 672
display total (pre-buffs)   = [888, 672, 321, 312, 552, 446, 381]
talent = max(20,50)*1000    = 50000
bond                        = 100.0f
personality byte / packed   = 5 / (5 << 16 = 0x00050000)
name window                 = "Lunamon\0" + 24 zero bytes
```

Resulting record bytes (R-relative, everything not listed = 0x00):
`R+0x000 = 02 00 00 00`, `R+0x004…0x023` name, `R+0x064 = 14 00 00 00`,
`R+0x068 = 6A A1 00 00` (41322), `R+0x070 = 78 03 00 00` (888), `R+0x074 = A0 02 00 00` (672),
`R+0x078… = 8F 01 00 00 / 30 01 00 00 / AB 00 00 00 / 98 00 00 00 / F7 00 00 00 / AB 00 00 00 / AB 00 00 00`,
`R+0x0D0 = 02`, `R+0x0F0 = 00 00 05 00`, `R+0x0F2 = 05`, `R+0x0F4 = 7F`,
`R+0x0FC = 01`, `R+0x100 = (max talent_acc for species 2) + 1`, `R+0x104 = 50 C3 00 00` (50000),
`R+0x108 = 02 00 00 00`, `R+0x140 = 00 00 C8 42` (100.0f), `R+0x144 = 01`,
`R+0x148 = nextRosterIndex`, `R+0x14C = <random 32-bit>`.

### 13.4 Constraints and side effects

- `talent accumulator` must be **unique per species** — the game requires unique
  `(db_id, talent_acc)` pairs; the editor fixes duplicates before every save
  (`save_data.py:1663-1687`). Compute `max(existing talent_acc for this species) + 1`.
- `creation_hash` must be a **new** non-zero 32-bit value; it is the only per-individual identity
  the app can use (`TimeStrangerSaveReader.kt:112`). Collisions are flagged by the reader.
- The editor's create path does **not** update: the header (digimon count, party ABI/levels),
  `roster_index`, the neighbouring record, the scan table, the field guide, or any skill list.
  No in-game acceptance report is published for `create_digimon` (unlike rename, which is
  accepted: `game-save-core/FORMAT_RESEARCH.md:103-108`). Flag this to users as experimental.
- Created Digimon have **no attachment skills and no learned skills** (all zero). The game gives
  them the basic attack; whether the UI shows an empty skill list is unverified (**GUESS**).

### 13.5 Delete

No source implements deletion. Native behaviour is compaction: the record is removed and the
following records shift up one slot, with the tail marked `active_flag = 0`
(`save_data.py:731-735` "when a Digimon is removed, the game shifts remaining entries up to fill
the gap and marks the tail as active_flag=0"). A safe Android delete = memmove of
`(boundaryAfter − target)` × stride bytes and a zeroed tail record, but the `roster_index` values
then need renumbering. **Not verified in-game** — mark as GUESS and gate it.

### 13.6 Clone / import reference

- clone: copy one stride from the source to the boundary, new `creation_hash`, `talent_acc + 1`,
  evo counter 0, `R+0x120 = 0`, `R+0x144 = 1` (`save_data.py:1182-1215`).
- export/import payload = `raw_b64` of **exactly 0x154 bytes** starting at `R` —
  i.e. one stride *plus* the neighbour's db_id (`save_data.py:1305-1327`, `:1329-1368`).
  For a clean Android format use 0x150 (main) / 0x158 (farm) instead.

---

## 14. Capacities and placement rules

| Container | Slots | Usable | Placement rule |
|---|---|---|---|
| party | 6 | slots 2..7 | `R+0x120 = 1`, `R+0x144 = 1`; party positions are *not* compacted |
| bank/box | 991 | slots 8..998 | contiguous active prefix from slot 8; insert only at the first `active_flag == 0` |
| farm | 107 | 0x053000..0x05C000 | separate region, farm slot index at `R+0x14C`; no insert path known |
| total | 999 + 107 | | header field 6 (`300`) and the editor note "1120 slots" are *not* the real capacity |

Party slot occupancy is flagged per record, so a party of fewer than 6 leaves `R+0x120 = 0`
records in the party window; the game tolerates that (the editor and reader both handle it).

---

## 15. IDs, counters and "save counters"

| Thing | Where | Rule |
|---|---|---|
| species id | `R+0x00` and its copy `R+0x108` | must match; 1..921 today |
| `roster_index` | `R+0x148` | 1..N in native records, sequential across the active prefix (party records store 1..5 and one 0 per `FORMAT_RESEARCH.md:116-118`); the editor's create leaves 0 |
| `creation_hash` | `R+0x14C` (main) / `R+0x154` (farm) | random 32-bit, non-zero; identity evidence only |
| `talent accumulator` | `R+0x100` | unique per species; +500 on evolution |
| save/format version | header field 0 | `5` |
| battle/encounter counter | `0x000900` (u32) | increments with encounters |
| play time | header field 5 (float seconds) + agent base `+0x50` (f64) | duplicated |
| save date/time | header fields 11..15 | rewritten by the game on save |
| field-guide registration counter | `0x000900`? no — see `save_layout.py:629-630` (`0x900` = field guide total + 199) | grows as entities are registered |

The game recomputes the header/date/counters on its next save, so a Digimon-only writer does not
need to touch them (the editor doesn't, except for the player name).

---

## 16. Writing and verification

### 16.1 Editor (`save_data.py:1689-1725`)

1. fix duplicate `talent_acc` values;
2. copy the original to `{save_dir}/backups/{name}.{timestamp}.bak`, prune to the 2 newest;
3. `AES-ECB-encrypt(bytes(self._data))`, write in place;
4. clear the dirty flag. **No readback verification, no checksum.**

### 16.2 Converter

No verification: decrypt → compress → concat → write; or decompress → concat → encrypt → write.

### 16.3 Recommended Android write protocol

```
1. read source file (raw bytes), detect container (PC if size == 3098176 else Switch)
2. decode to `plain` (AES-ECB decrypt, or header + LZ4 block decode with 3097152-byte output)
3. validate: header regex, size, record alignment, target record present (existing reader)
4. edit only the intended bytes on a copy of `plain`
5. re-verify in memory: for a PC round trip, encrypt(decrypt(original)) == original
   (a fast self-test of the codec), and every byte outside the edit window equals the source
6. re-read the edited `plain` with the reader and assert the expected field values
7. re-encode to the SAME container the user picked (PC: AES; Switch: header + LZ4 block)
8. write to a new file (never in place), under a new name, with a .bak of the original;
   optionally re-verify by decoding the written file and re-running the reader
```

Deterministic checks that catch real bugs:
- `plain.size == 3098176` and `header` matches;
- `encrypt(decrypt(x)) == x` — proves key/mode/alignment;
- `lz4_decode(lz4_encode(payload)) == payload` — proves the block codec;
- record key `main:<R>` still resolves to the same species/name/level after the round trip;
- byte-diff of `plain` vs `plainAfter` == exactly the intended window (the pattern used by
  `TimeStrangerWrite.kt:220-239`).

---

## 17. Where users find the files (for short in-app hints)

### PC / Steam

```
<SteamLibrary>\steamapps\common\Digimon Story Time Stranger\gamedata\savedata\<steamID64>\NNNN.bin
```
- `NNNN.bin` = save slot, `0000.bin` is the **autosave** (`save_layout.py:23`,
  `save_data.py:491-535`, `save_data.py:559-574`).
- `0000.bin` … `NNNN.bin` are 3,098,176 bytes each; `slot_NNNN.bin` (720 B) and
  `sysdata_dx11.bin` (992 B) sit beside them.
- Steam app id **1984270**; Steam Cloud mirror:
  `Steam\userdata\<userID>\1984270\remote\savedata00.dat` (`save_layout.py:24-25`).
- The editor auto-detects `%ProgramFiles(x86)%\Steam\steamapps\common\Digimon Story Time Stranger\gamedata\savedata`
  and lists numeric sub-folders as Steam accounts (`save_data.py:515-535`).

### Nintendo Switch (JKSV)

```
sdmc:/JKSV/<game name>/<backup name>/…
```
- Backups are produced by **JKSV** (JK's Save Manager, modded console) and consist of
  `NNNN.bin` + `slot_NNNN.bin`, exported either as a folder or as a ZIP
  (converter `README.md:15-21`, `main.js:60-166`).
- The converter expects the ZIP's entries to be named `NNNN.bin` / `slot_NNNN.bin`, optionally
  under a `savedata/` prefix, and adds new entries under `savedata/` when missing
  (`main.js:121`, `main.js:136`, `main.js:148-153`).
- Restoring = put the converted ZIP back where JKSV expects it and restore from the console.
- **GUESS:** the exact JKSV title folder name, the title id and the on-SD path are not evidenced
  by either repo. Suggested hint text, phrased so it stays true:
  *"Switch: in JKSV, back up Digimon Story: Time Stranger, then pick the `0000.bin` from that
  backup (or the ZIP JKSV exported). The converter needs the original backup ZIP as a template to
  rebuild it."*

---

## 18. Do the existing PC reader offsets agree with the editor? (critical check)

**Yes — every field the Kotlin reader touches agrees with the editor, exactly.** Two *semantic*
differences exist (not offsets), and one misleading label in the source docs.

| Fact | Kotlin reader (`TimeStrangerSaveReader.kt`) | Editor (`save_layout.py` / `save_data.py`) | Agree? |
|---|---|---|---|
| file size | 3,098,176 (:126) | 3,098,176 (`save_crypto.py:11`) | ✅ |
| AES key / mode | ASCII "3962776754555883", ECB/NoPadding (:16-19) | hex `3339…3833` = same ASCII (:9, `save_layout.py:18`) | ✅ |
| header magic | `^[0-9]{1,3},\s*3097152,` (:32) | field 1 = `3097152` (`save_layout.py:97-115`) | ✅ |
| party/bank base | 0x1000 (:35) | 0x1000 (`save_layout.py:43`, `save_data.py:786`) | ✅ |
| party/bank end | 0x53000 (:35) | 0x53000 (`save_data.py:788`) | ✅ |
| main stride | 0x150 (:35) | 0x150 (`save_layout.py:246`) | ✅ |
| farm base / end | 0x53000 / 0x5C000 (:58) | 0x53000 / 0x5C000 (`save_layout.py:45`) | ✅ |
| farm stride | 0x158 (:58) | 0x158 (`save_layout.py:653`) | ✅ |
| species id | `u32(record+0x00)` (:97) | `db_id` at `N−0x04` (`save_layout.py:257`) | ✅ |
| species copy check | `u32(name+0x104) == species` (:98) | `db_id_copy` at `+0x104`, 100/100 match (`save_layout.py:329`) | ✅ |
| name | 32 B UTF-8 at `name+0` (:94) | same, `+0x000` (`save_layout.py:258`) | ✅ |
| level | `u32(name+0x60)` (:99) | `+0x060` (`save_layout.py:262`) | ✅ |
| total EXP | `u32(name+0x64)` (:113) | `+0x064` (`save_layout.py:263`) | ✅ |
| personality | byte `name+0xEE` (:100) | `+0x0EE` (`save_layout.py:318`) | ✅ |
| active flag | `u32(name+0x140)` (:43) | `+0x140` (`save_layout.py:359`) | ✅ |
| creation hash | `u32(name+0x148)`, farm `+0x150` (:112) | `+0x148` / farm `+0x150` (`save_layout.py:361`, `:658`) | ✅ |
| talent raw | `u32(name+0x100)` (:114) | `+0x100` (`save_layout.py:328`) | ✅ |
| bond | f32 `name+0x13C` (:108) | `+0x13C` (`save_layout.py:356`) | ✅ |
| evo history | `name+0x108 + i*4`, i<5 (:115) | `+0x108..+0x118` (`save_layout.py:332-336`) | ✅ |
| record snapshot size | `name+0x14C` main / `name+0x154` farm (:95) | matches the stride, see §7.3 | ✅ |
| party slots | indices 0,1 skipped; 2..7 party (:42-47) | `PARTY_SLOTS = 8` incl. 2 sentinels (`save_data.py:785`) | ✅ |
| farm position | `position = index + 1` (:62) | 1-based `farm_slot_index` (`save_layout.py:656`) | ✅ |

Discrepancies (all non-offset):

1. **Box boundary semantics.** The editor *counts* the first `active_flag == 0` record at the
   boundary as a real box member ("First active=0 entry is the box list head (newest entry)")
   and then **stops** scanning (`save_data.py:806-815`). The Kotlin reader flags that same record
   `INACTIVE_BOUNDARY` and keeps scanning the tail, flagging it `INACTIVE_TAIL`
   (`TimeStrangerSaveReader.kt:44-53`). Same bytes, different ownership claim. For insertion both
   agree on the target slot (the boundary), so this does not affect writing; it does mean the
   editor reports one more "box" Digimon than the Kotlin reader reports as active.
   The Kotlin behaviour is the conservative one and should stay.
2. **Inactive records.** The editor simply stops; the Kotlin reader exposes them with issues and
   `TimeStrangerEdits.activateInactiveIndividual` can flip one flag back to 1
   (`TimeStrangerWrite.kt:162-214`). No editor equivalent exists — a feature gap, not a conflict.
3. **`next_db_id` is not a real field** (§7.3). The editor's docs call it a linked-list pointer and
   the app's `FORMAT_RESEARCH.md:96-99` concluded it is "mostly maintained but not authoritative".
   Both are describing the next record's species id. Do not build a chain, do not repair one.
   This also means the editor's 0x154-byte clone copy and its `dest+0x14C = 0` write are
   off-by-one-record artefacts; an Android writer must copy exactly one stride.
4. **The app's `TimeStrangerWrite.renameIndividual` zero-fills only up to the new name + 1
   terminator and leaves residue**, which matches native behaviour (`TimeStrangerWrite.kt:44-54`);
   the editor zeroes the full 32-byte window. Prefer the app's behaviour.
5. **`sysdata_dx11.bin` (992 B, AES) and `slot_NNNN.bin` (720 B, plaintext)** are not handled by
   the app at all and are not needed for a Digimon reader; the converter carries `slot_*` through
   untouched and ignores `sysdata_dx11.bin`.

Nothing in the Kotlin reader contradicts the editor on byte offsets, sizes, strides or field
semantics. The PC reader can be trusted as the field authority for the shared layout, and it will
read Switch saves unchanged once the Switch container is decoded.

---

## 19. Implementation checklist for the Android app

1. **Container abstraction**: `TimeStrangerContainer` gains two variants
   `PcAesEcb` (size 3,098,176) and `SwitchLz4` (size ≥ 1025). `decode(bytes) -> plain(3,098,176)`
   and `encode(plain) -> bytes`. Keep the existing AES code path as-is for PC.
2. **Detection**: size == 3,098,176 → try AES + header; otherwise try `LZ4 block decode` of
   `bytes[1024:]` into 3,097,152 bytes and require the header to match. Reject anything else with
   `UNSUPPORTED_FORMAT`.
3. **Reader**: keep the current strided reader; add the fields that exist in the editor but not in
   the reader today (HP/SP, 7 white stats, 7 blue stats, talent, bond already there, equip,
   4 attach skills, roster index, evo/transform counters, food preference).
4. **Species mapping**: ship `species.json` (475 rows) as an asset; map `nativeSpeciesId` → name.
   Mark unknown ids as unmapped rather than guessing.
5. **Writer** (new): implement §13 for create and §16.3 for the write protocol; refuse farm
   records, duplicate `talent_acc`, and any edit that changes a byte outside the intended window.
6. **Converter** (new): §4 — decode both directions, no field remapping. Gate the Switch→PC
   direction as "tested by the community tool", PC→Switch as "experimental".
7. **UX hints**: §17 paths; show container type (PC/Switch) per imported file.

---

## 20. What is *not* answered (see STATUS.md for the full list)

- In-game acceptance of a brand-new record (`create_digimon`) has never been reported.
- Whether the Switch build accepts an arbitrary valid LZ4 block.
- Whether any platform-specific field exists inside the 3,097,152-byte payload (none observed, but
  no Switch sample was analysed).
- Deletion/compaction, party reordering, and farm inserts have no reference implementation.
- No checksum exists, so there is no integrity signal to verify a write beyond structural checks.

---

## 21. Source index

| Fact | File:line |
|---|---|
| AES key / size | `analysis/time-stranger/DSTS-Save-Editor/save_crypto.py:9-27` |
| Regions | `…/save_layout.py:33-79` |
| Header fields | `…/save_layout.py:96-115` |
| Digimon field map | `…/save_layout.py:255-363` |
| Field offset constants | `…/save_layout.py:365-431` |
| Farm struct | `…/save_layout.py:636-693` |
| slot_/sysdata | `…/save_layout.py:696-713` |
| Scan table | `…/save_layout.py:582-596` |
| Personalities | `…/save_layout.py:599-604`, DB `personalities` |
| Roster parse | `…/save_data.py:729-960` |
| Field writers | `…/save_data.py:964-1064` |
| find_empty_slot | `…/save_data.py:1088-1114` |
| clone | `…/save_data.py:1182-1215` |
| create | `…/save_data.py:1219-1301` |
| export/import | `…/save_data.py:1305-1368` |
| talent_acc uniqueness | `…/save_data.py:1663-1687` |
| save (encrypt + backup) | `…/save_data.py:1689-1725` |
| EXP/growth lookups | `…/save_data.py:364-412` |
| Level-change behaviour | `…/ui/main_window.py:708-732` |
| Create dialog | `…/ui/digimon_creator.py:16-216` |
| Growth/EXP tests | `…/tests/test_exp_and_growth.py` |
| Switch container | `analysis/time-stranger/raw-converter/main.js:8`, `:97-140` |
| Converter ZIP handling | `…/main.js:60-67`, `:116-166` |
| Existing app reader | `game-save-core/src/main/kotlin/com/tamerslab/gamesave/TimeStrangerSaveReader.kt` |
| Existing app writer | `game-save-core/src/main/kotlin/com/tamerslab/gamesave/TimeStrangerWrite.kt` |
| Prior research notes | `game-save-core/FORMAT_RESEARCH.md` |
