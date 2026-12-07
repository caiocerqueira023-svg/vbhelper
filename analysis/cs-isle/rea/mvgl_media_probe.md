# `resources/media/M100..M104.mvgl` — format investigation (T1)

Date: 2026-12-05. Analyst: `rea-exe`. Related: [REA_FINDINGS.md](REA_FINDINGS.md) §2.

## Verdict

The five files in `resources/media/` — the ones the executable registers at startup as
`media/%s` with ids 100–104 — are **DSCS-XOR-encrypted font files**, not MDB1 archives and
not DigiFarm scene packs:

| file | size (B) | ciphertext prefix | decrypted prefix | format | font family (`name` id 1) / PostScript (id 6) |
|---|---|---|---|---|---|
| `M100.mvgl` | 6 194 448 | `0e 82 9b 1e …` | `OTTO` | OpenType/CFF, CJK vertical (`VORG`, `vhea/vmtx`) | `FOT-スキップ Std B` / `SkipStd-B` |
| `M101.mvgl` | 394 692 | `41 d7 cf 51 …` | `00 01 00 00` | TrueType (`glyf`, `morx`, `feat`) | `デジ語フォント` / `digifont` |
| `M102.mvgl` | 7 095 668 | `41 d7 cf 51 …` | `00 01 00 00` | TrueType (`glyf`, `mort`) | `DFPHeiBold-B5` / `DFHei-Bd-HKP-BF` (Big5 Chinese) |
| `M103.mvgl` | 1 749 448 | `0e 82 9b 1e …` | `OTTO` | OpenType/CFF | `FOTK-YDGothic 140` / `FOTKYDGothic140` |
| `M104.mvgl` | 2 003 824 | `0e 82 9b 1e …` | `OTTO` | OpenType/CFF | `FOT-ドットゴシック16 Std M` / `DotGothic16Std-M` |

Share of the 5:5 numbers with the five islands is coincidental. `M100`/`M104` (and
`M101`/`M102`) share long **ciphertext** prefixes because their decrypted sfnt headers are
identical (`OTTO…`, same table layout) — the keystream is global, not per-file.

MVGLTools (`--mode=unpack-mvgl`) says "not an MDB1 file" because after decryption the magic
is an sfnt magic (`OTTO` / `0x00010000`), never `MDB1`.

## Cipher

The PC (Steam) release encrypts `.mvgl` bytes with an XOR keystream documented by DSCSTools
(`analysis/cs-sleuth/dscstools/MVGLTools/include/MDB1.h`, `cryptArray`):

```
plain[off+i] = cipher[off+i] ^ CRYPT_KEY_1[(off+i) % 997] ^ CRYPT_KEY_2[(off+i) % 991]
```

* XOR only, no length change, offset-based (so a prefix decrypt at file offset 0 is exact;
  arbitrary ranges work by passing the absolute offset).
* Same stream is used for `DSDB.steam.mvgl` (MDB1 archive). `MVGLTools` wraps file I/O in
  `dscs_ifstream`/`dscs_ofstream` which apply this XOR transparently, so every unpack of the
  game archives already relies on it; only the "these must be MDB1" check stops MVGLTools
  from touching the fonts.

Control check performed by the probe: decrypting the first bytes of
`resources/DSDB.steam.mvgl` (`0c 92 8d 60 69 22 b9 42 …`) with the same keystream yields
`4d 44 42 31 d5 de d5 de …` = `MDB1` — the keystream identity is confirmed on a known file.

## Reproducible probe

* Script: [`mvgl_probe.py`](mvgl_probe.py) (stdlib only, Python 3.10+).
* It **copies** each `M1xx.mvgl` to a scratch dir under `%TEMP%`
  (`--scratch`, default auto-created) and only ever reads the copies; the game install is
  read-only input and is not modified.
* It parses `CRYPT_KEY_1`/`CRYPT_KEY_2` directly out of
  `analysis/cs-sleuth/dscstools/MVGLTools/include/MDB1.h`, decrypts the header, parses the
  sfnt table directory, reads/decrypts the `name` table at its true file offset, and lists
  font families. It also records full-file SHA-256s and negative results for the save
  cipher and zlib.

Run (bundled Python on this host):

```
python analysis/cs-isle/rea/mvgl_probe.py --scratch "%TEMP%\cs-isle-mvgl-probe"
```

Observed output (`report.json` committed as
[`mvgl_probe_report.json`](mvgl_probe_report.json)):

```
[control] DSDB.steam.mvgl: 0c928d606922b942 -> b'MDB1\xd5\xde\xd5\xde' (MDB1 magic: True)
[M100.mvgl]  6194448 B  cipher=0e829b1e -> 'OTTO'        tables=15 families=['FOT-\\u30b9\\u30ad\\u30c3\\u30d7 Std B', 'SkipStd-B']
[M101.mvgl]   394692 B  cipher=41d7cf51 -> '\x00\x01\x00\x00' tables=17 families=['\\u30c7\\u30b8\\u8a9e\\u30d5\\u30a9\\u30f3\\u30c8', 'digifont']
[M102.mvgl]  7095668 B  cipher=41d7cf51 -> '\x00\x01\x00\x00' tables=17 families=['DFPHeiBold-B5', 'DFHei-Bd-HKP-BF']
[M103.mvgl]  1749448 B  cipher=0e829b1e -> 'OTTO'        tables=11 families=['FOTK-YDGothic 140', 'FOTKYDGothic140']
[M104.mvgl]  2003824 B  cipher=0e829b1e -> 'OTTO'        tables=15 families=['FOT-\\u30c9\\u30c3\\u30c8\\u30b4\\u30b7\\u30c3\\u30af16 Std M', 'DotGothic16Std-M']
VERDICT: all five decrypt to OpenType (OTTO) fonts
```

(Output here was ASCII-escaped for the console; `report.json` carries the real Unicode
strings.)

## Evidence from the executable (why these five files are registered at all)

* `FUN_140278370` (startup init) calls `FUN_1404f8f30("..\\resources")`, initialises the
  media registry, then calls `FUN_14027a400` five times with `(id, "M1xx.mvgl", float)`:
  ids `0x64..0x68` = 100..104 and floats 1.01 / 0.72 / 0.73 / 0.85 / 0.72.
  Assembly at `0x14027847b`–`0x1402784f3`; evidence
  `ev_091cf2b8f7d89abbbfbdb0e530a87a98662e180acd47cf005dda8835c0c5c69e`.
* `FUN_14027a400` formats `"media/%s"` (`0x140a45508`) and inserts an entry into the
  static media registry `DAT_140f208b8` via `FUN_14052b3b0`
  (`ev_a7e7e976aaecbf4d56d6d9c137ba1ef500bda29ae36f1442176dfb64a147381d`,
  `ev_95c53ec57609d542af2cda707551ed89fec1b334589ff88b8dae27b9197f230f`).
  Registry: fixed **8 slots**, stride `0x44` (`int id; char name[0x3c]; uint32 field`), count
  at `+0x27c`. Only five are used.
* This is a font/UI resource list, not a scene loader: there is no mesh/geometry consumer of
  this registry in the traced exe path, and the dumped files are fonts.

Secondary source agreeing: `analysis/cs-sleuth/dscstools/docs/notes.txt:9` —
`resources\media\.*mvgl — OpenType — Font files, encrypted`.

## Things that were tested and rejected

| hypothesis | test | result |
|---|---|---|
| M1xx are encrypted **MDB1** archives (MVGLTools bug) | decrypt prefix with MDB1 stream, check `MDB1` magic | no — `OTTO`/`TTF` sfnt magic |
| M1xx are a different container encrypted with the **save cipher** (`@Lilimon`/`@Tokomon`/`@Dagomon` keys) | save-cipher decrypt of block 0 (see `report.json → files.*.save_cipher_candidate_prefix16`) | no — no known magic; also the save cipher is a 843 568-byte whole-file format, not these sizes |
| M1xx are zlib/lz4/doboz payloads | zlib probe of raw and decrypted prefixes | no (raw is high entropy; decrypted prefix is a valid sfnt header) |

## What the five fonts are (inference, low risk)

`M100`/`M103`/`M104` (FOT- family) are Japanese CFF fonts used for CJK UI text;
`M101` is the in-universe "Digi-language" font used for Digimon/Eden text (TrueType with
`morx/feat`); `M102` (`DFPHeiBold-B5`) is the traditional-Chinese font for the Asian
release. The per-entry floats in the exe (1.01 / 0.72 / 0.73 / 0.85 / 0.72) plausibly
normalise font metrics, but their meaning was not established.

## Impact on the CS-island task

None required. The media M1xx files are irrelevant to the DigiFarm island placeholder: the
island art is the DSDB `digifarm_top01..05.img` (DDS) + `.geom/.skel/.name/.anim` set. Do
**not** spend effort decrypting M1xx expecting 3D scene data; if the team ever wants the
fonts, `mvgl_probe.py` already documents how to remove the XOR layer (full-file decrypt is
length-preserving and cheap).
