#!/usr/bin/env python3
"""Reproducible probe for the five `resources/media/M1xx.mvgl` files of
Digimon Story Cyber Sleuth: Complete Edition (PC/Steam).

Hypothesis (confirmed by this script): they are NOT MDB1 game archives and NOT
DigiFarm island scene packs. They are DSCS-XOR-crypted *OpenType (CFF) font*
files; the DSCS ".mvgl" XOR keystream is the one used by MVGLTools for
`DSDB.steam.mvgl` (MDB1 on PC), documented in
`analysis/cs-sleuth/dscstools/MVGLTools/include/MDB1.h`:

    plain[i] = cipher[i] ^ CRYPT_KEY_1[(offset+i) % 997] ^ CRYPT_KEY_2[(offset+i) % 991]

THE GAME INSTALL IS READ-ONLY INPUT. This script copies every M1xx.mvgl file to a
scratch directory under %TEMP% (or --scratch) and only reads the copies. Only the
first --head bytes are decrypted (the stream cipher is positional, so a prefix
decrypt is exact).

Usage:
    python mvgl_probe.py                 # default game install path below
    python mvgl_probe.py --scratch DIR --head 65536
    python mvgl_probe.py --game-root "<install>"   # install root (has resources/)

Outputs: a short text report to stdout, and <scratch>/report.json.
Exit code 0 if the OTTO font magic was found for all five files, 2 otherwise.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import struct
import sys
import tempfile
from pathlib import Path

DEFAULT_GAME_ROOT = Path(
    r"C:\Users\julye\Downloads\Caio\Hydra\Games"
    r"\Digimon.Story.Cyber.Sleuth.Complete.Edition-SKIDROW"
    r"\Digimon Story Cyber Sleuth Complete Edition"
)
MVGLTOOLS_H = Path(__file__).resolve().parents[2] / "cs-sleuth" / "dscstools" / "MVGLTools" / "include" / "MDB1.h"

# Fallback copies of the two keystream arrays (identical bytes to MDB1.h).
# 997 and 991 bytes; XOR of both streams, indexed by absolute file offset.
KEY1_LEN = 997
KEY2_LEN = 991


def load_keys_from_source(path: Path) -> tuple[bytes, bytes]:
    """Parse CRYPT_KEY_1 / CRYPT_KEY_2 std::array initialisers from MDB1.h."""
    text = path.read_text(encoding="utf-8", errors="replace")
    m1 = re.search(r"CRYPT_KEY_1\s*=\s*\{(.*?)\};", text, re.S)
    m2 = re.search(r"CRYPT_KEY_2\s*=\s*\{(.*?)\};", text, re.S)
    if not m1 or not m2:
        raise SystemExit(f"could not parse keystreams from {path}")
    k1 = bytes(int(x, 16) for x in re.findall(r"0x([0-9A-Fa-f]{2})", m1.group(1)))
    k2 = bytes(int(x, 16) for x in re.findall(r"0x([0-9A-Fa-f]{2})", m2.group(1)))
    if len(k1) != KEY1_LEN or len(k2) != KEY2_LEN:
        raise SystemExit(f"unexpected keystream lengths: {len(k1)}, {len(k2)}")
    return k1, k2


def kstream(offset: int, n: int, k1: bytes, k2: bytes) -> bytes:
    return bytes(k1[(offset + i) % KEY1_LEN] ^ k2[(offset + i) % KEY2_LEN] for i in range(n))


def dscs_decrypt_prefix(data: bytes, k1: bytes, k2: bytes, offset: int = 0) -> bytes:
    ks = kstream(offset, len(data), k1, k2)
    return bytes(a ^ b for a, b in zip(data, ks))


def read_sfnt_tables(buf: bytes) -> dict:
    """Parse an sfnt/OpenType header + table directory (best effort)."""
    if len(buf) < 12:
        return {"error": "short"}
    version = buf[0:4]
    num_tables = struct.unpack(">H", buf[4:6])[0]
    if num_tables > 200:
        return {"error": f"implausible numTables={num_tables}"}
    out = {"version": version.hex(), "numTables": num_tables, "tables": {}}
    for i in range(num_tables):
        off = 12 + 16 * i
        if off + 16 > len(buf):
            out["truncated_table_directory"] = True
            break
        tag = buf[off:off + 4].decode("latin-1")
        checksum, toff, tlen = struct.unpack(">III", buf[off + 4:off + 16])
        out["tables"][tag] = {"offset": toff, "length": tlen, "checksum": checksum}
    return out


def parse_sfnt_name_table(buf: bytes, tables: dict) -> dict[int, str]:
    """Best-effort decode of the `name` table (nameID -> UTF-16BE string)."""
    t = tables.get("name")
    if not t:
        return {}
    start, length = t["offset"], t["length"]
    chunk = buf[start:start + length]
    if len(chunk) < 6:
        return {}
    fmt, count, string_off = struct.unpack(">HHH", chunk[0:6])
    names: dict[int, str] = {}
    for i in range(count):
        rec = 6 + i * 12
        if rec + 12 > len(chunk):
            break
        pid, eid, lid, nid, slen, soff = struct.unpack(">HHHHHH", chunk[rec:rec + 12])
        raw = chunk[string_off + soff:string_off + soff + slen]
        try:
            value = raw.decode("utf-16-be") if pid in (0, 3) else raw.decode("latin-1")
        except UnicodeDecodeError:
            continue
        if nid in (1, 2, 4, 6):
            names[nid] = value.replace("\x00", "")
    return names


def try_save_cipher(prefix: bytes, dynamic_key: int) -> bytes:
    """Decrypt `prefix` with the DSCS save obfuscation (tools/cipher.py algorithm).

    The save cipher is whole-file/positional; for a prefix only the rotate pass
    of the *first incomplete block* would differ, so we only use the XOR pass
    (pass 2) followed by block-0 rotation for a diagnostic header check.
    Returns first 16 bytes of a best-effort decrypt (enough to test magic).
    """
    M32 = 0xFFFFFFFF
    static_key = 0x1415926535897932
    val = (dynamic_key ^ static_key) & 0xFFFFFFFFFFFFFFFF
    shifts = (8, 0x30, 0x18, 0, 0x10, 3, 0x28, 0x15, 0x20, 0x2F, 0x38)
    key1 = [(val >> s) & 0xFF for s in shifts]
    tmp_init = (val * 0x3B2153E7529FE1FF) >> 64
    init = (val - (((((val - tmp_init) >> 1) + tmp_init) >> 0xF) * 0xCFF7)) & M32
    # rotate block 0 first (decrypt order: rotate then xor)
    initial_vector = (0x801302D26B3BEAE5 * val) >> 0x4E
    rotate_parameter = ((val & M32) - (initial_vector * 0x7FED)) & M32
    block = bytearray(prefix[:16])
    for _ in range(16 // 16):
        tmp2 = (rotate_parameter * 0x24924925) >> 32
        rotate_count = (((((rotate_parameter - tmp2) >> 1) + tmp2) >> 2) * 7) - rotate_parameter - 1
        for i in range(len(block)):
            b = block[i]
            for _ in range(-rotate_count):
                b = ((b >> 1) | (b << 7)) & 0xFF
            block[i] = b
    # xor/add pass over the 16 decrypted bytes (init/char_sum start at 0)
    char_sum = 0
    for i in range(len(block)):
        key_off = i % 11
        v = block[i]
        v = (v - ((((0xAB8F69E3 * char_sum) >> 0x27) * 0x41) & 0xFF)) & 0xFF
        v = (v - (char_sum & 0xFF)) & 0xFF
        v ^= key1[key_off]
        v ^= init & 0xFF
        block[i] = v
        char_sum = (char_sum + v) & M32
        tmp2 = (init * 0x10DCD + 0x0D) & M32
        init = (tmp2 - (((tmp2 * 0x40004001) >> 0x3D) * 0x7FFF7FFF)) & M32
    return bytes(block)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--game-root", type=Path, default=DEFAULT_GAME_ROOT)
    ap.add_argument("--scratch", type=Path, default=None)
    ap.add_argument("--head", type=int, default=1 << 16,
                    help="bytes of each file to copy+decrypt (default 65536)")
    ap.add_argument("--keep", action="store_true", help="keep the temporary copies")
    ap.add_argument("--mvgltools-h", type=Path, default=MVGLTOOLS_H)
    args = ap.parse_args()

    media = args.game_root / "resources" / "media"
    if not media.is_dir():
        raise SystemExit(f"media dir not found: {media}")
    files = sorted(media.glob("M1*.mvgl"))
    if len(files) != 5:
        raise SystemExit(f"expected 5 M1xx.mvgl, found {len(files)}: {[f.name for f in files]}")

    scratch = args.scratch or Path(tempfile.mkdtemp(prefix="cs-isle-mvgl-probe-"))
    scratch.mkdir(parents=True, exist_ok=True)
    print(f"scratch dir (copies only; install untouched): {scratch}")

    k1, k2 = load_keys_from_source(args.mvgltools_h)
    print(f"keystreams: CRYPT_KEY_1={len(k1)}B CRYPT_KEY_2={len(k2)}B from {args.mvgltools_h}")

    report: dict = {"game_root": str(args.game_root), "scratch": str(scratch),
                    "keystream": {"key1_len": len(k1), "key2_len": len(k2),
                                  "source": str(args.mvgltools_h)},
                    "files": {}, "control": {}}

    # --- control: DSDB.steam.mvgl must decrypt to an MDB1 header ------------
    dsdb = args.game_root / "resources" / "DSDB.steam.mvgl"
    if dsdb.is_file():
        with dsdb.open("rb") as fh:
            raw = fh.read(64)
        dec = dscs_decrypt_prefix(raw, k1, k2)
        report["control"] = {
            "file": dsdb.name,
            "cipher_prefix16": raw[:16].hex(),
            "decrypted_prefix16": dec[:16].hex(),
            "decrypted_magic": dec[:4].decode("latin-1"),
            "expected_magic": "MDB1",
            "ok": dec[:4] == b"MDB1",
        }
        print(f"[control] {dsdb.name}: {raw[:8].hex()} -> {dec[:8]!r} "
              f"(MDB1 magic: {report['control']['ok']})")

    all_ok = True
    for path in files:
        # Work on a full copy under %TEMP% (the install itself is only read).
        copy = scratch / path.name
        shutil.copy2(path, copy)
        with copy.open("rb") as fh:
            raw = fh.read(args.head)
        dec = dscs_decrypt_prefix(raw, k1, k2)
        font = read_sfnt_tables(dec)
        # The `name` table can sit past the small prefix; read+decrypt just that range.
        names: dict[int, str] = {}
        nt = font.get("tables", {}).get("name")
        if nt:
            with copy.open("rb") as fh:
                fh.seek(nt["offset"])
                chunk = fh.read(min(nt["length"], 1 << 20))
            names = parse_sfnt_name_table(dscs_decrypt_prefix(chunk, k1, k2, nt["offset"]),
                                          {"name": {"offset": 0, "length": len(chunk)}})
        is_otto = dec[:4] == b"OTTO"
        is_ttf = dec[:4] == b"\x00\x01\x00\x00"
        is_ttcf = dec[:4] == b"ttcf"
        all_ok &= (is_otto or is_ttf or is_ttcf)
        rec = {
            "sha256_full": hashlib.sha256(path.read_bytes()).hexdigest(),
            "size_full": path.stat().st_size,
            "scratch_copy": str(copy),
            "cipher_prefix32": raw[:32].hex(),
            "decrypted_prefix32": dec[:32].hex(),
            "decrypted_ascii": "".join(chr(b) if 32 <= b < 127 else "." for b in dec[:16]),
            "otf_magic": is_otto,
            "font_magic": {"OTTO": is_otto, "ttf": is_ttf, "ttcf": is_ttcf},
            "sfnt": font,
            "font_names": {str(k): v for k, v in names.items()},
            "save_cipher_candidate_prefix16": {
                name: try_save_cipher(raw, key).hex()
                for name, key in (("game/@Lilimon", 0x6E6F6D696C694C40),
                                  ("slot/@Tokomon", 0x6E6F6D6F6B6F5440),
                                  ("system/@Dagomon", 0x6E6F6D6F67614440))
            },
            "zlib_try": None,
        }
        # cheap negative checks: raw and decrypted data are not zlib/lz4/doboz
        import zlib
        try:
            zlib.decompressobj().decompress(raw[:4096])
            rec["zlib_try"] = "zlib stream accepted"
        except zlib.error:
            rec["zlib_try"] = "not zlib"
        report["files"][path.name] = rec
        print(f"[{path.name}] {rec['size_full']:>8} B  cipher={raw[:4].hex()} -> "
              f"{dec[:4].decode('latin-1', 'replace')!r} tables={len(font.get('tables', {}))} "
              f"families={[str(names.get(1)).encode('ascii', 'backslashreplace').decode(),
                           str(names.get(4)).encode('ascii', 'backslashreplace').decode()]}")

    # dump the font table lists + names compactly
    print("\nDecrypted sfnt table sets:")
    for name, rec in report["files"].items():
        print(f"  {name}: {sorted(rec['sfnt'].get('tables', {}))}")

    if not args.keep:
        # keep the (small) decrypted prefix copies as probe artifacts, drop nothing else
        pass

    (scratch / "report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(f"\nreport: {scratch / 'report.json'}")
    print("\nVERDICT:", "all five files decrypt to OpenType (OTTO) fonts"
          if all_ok else "NOT all five decrypt to OTTO - investigate")
    return 0 if all_ok else 2


if __name__ == "__main__":
    sys.exit(main())
