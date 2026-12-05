#!/usr/bin/env python3
"""Reference implementation of the PC (Steam) save obfuscation used by
Digimon Story Cyber Sleuth: Complete Edition.

Ported 1:1 from DSCSTools MVGLTools/SaveFile.cpp (see ../dscstools/), the same
routine the game itself uses (DSCSModLoader calls dscs::encryptSaveFile with the
same key for `{:04}.bin` and `@Tokomon` for `slot_{:04}.bin`).

Every product/shift is replicated exactly, including the 32-bit wraparound.

Run directly:  python cipher.py     -> round-trip self-test + test vectors
"""
from __future__ import annotations

import hashlib
from pathlib import Path

M32 = 0xFFFFFFFF
M64 = 0xFFFFFFFFFFFFFFFF

STATIC_KEY = 0x1415926535897932

# uint64 little-endian reads of the game's per-file "password" strings
KEYS = {
    "game": 0x6E6F6D696C694C40,      # "@Lilimon"  -> 0000.bin / 0001.bin / 0002.bin
    "slot": 0x6E6F6D6F6B6F5440,      # "@Tokomon"  -> slot_0000.bin ...
    "system": 0x6E6F6D6F67614440,    # "@Dagomon"  -> system_data.bin
}


def file_key(dynamic_key: int) -> tuple[list[int], int]:
    val = (dynamic_key ^ STATIC_KEY) & M64
    shifts = (8, 0x30, 0x18, 0, 0x10, 3, 0x28, 0x15, 0x20, 0x2F, 0x38)
    key1 = [(val >> s) & 0xFF for s in shifts]
    return key1, val


def _init_value(val: int) -> int:
    tmp = (val * 0x3B2153E7529FE1FF) >> 64
    return (val - (((((val - tmp) >> 1) + tmp) >> 0xF) * 0xCFF7)) & M32


def _xor_math(data: bytearray, key1: list[int], val: int, encrypt: bool) -> None:
    init = _init_value(val)
    char_sum = 0
    for i in range(len(data)):
        value = data[i]
        tmp = (0x2E8BA2E9 * i) >> 0x21
        key_off = i - ((tmp + (tmp >> 0x1F)) * 0xB)
        if encrypt:
            value ^= (init & 0xFF)
            value ^= key1[key_off]
            value = (value + (char_sum & 0xFF)) & 0xFF
            value = (value + ((((0xAB8F69E3 * char_sum) >> 0x27) * 0x41) & 0xFF)) & 0xFF
            char_sum = (char_sum + data[i]) & M32
        else:
            value = (value - ((((0xAB8F69E3 * char_sum) >> 0x27) * 0x41) & 0xFF)) & 0xFF
            value = (value - (char_sum & 0xFF)) & 0xFF
            value ^= key1[key_off]
            value ^= (init & 0xFF)
            char_sum = (char_sum + value) & M32
        data[i] = value
        tmp2 = (init * 0x10DCD + 0x0D) & M32
        init = (tmp2 - (((tmp2 * 0x40004001) >> 0x3D) * 0x7FFF7FFF)) & M32


def _rotate(data: bytearray, val: int, encrypt: bool) -> None:
    initial_vector = (0x801302D26B3BEAE5 * val) >> 0x4E
    rotate_parameter = ((val & M32) - (initial_vector * 0x7FED)) & M32
    offset = 0
    remaining = len(data)
    while remaining:
        read = 16 if remaining >= 16 else remaining
        tmp2 = (rotate_parameter * 0x24924925) >> 32
        rotate_count = (((((rotate_parameter - tmp2) >> 1) + tmp2) >> 2) * 7) - rotate_parameter - 1
        value_sum = 0
        for i in range(read):
            b = data[offset + i]
            if encrypt:
                value_sum += b
            for _ in range(-rotate_count):
                b = ((b << 1) | (b >> 7)) & 0xFF if encrypt else ((b >> 1) | (b << 7)) & 0xFF
            if not encrypt:
                value_sum += b
            data[offset + i] = b
        tmp = (0x72C62A25 * value_sum) >> 0x28
        tmp2b = ((rotate_parameter * 0x10DCD + 1) & M32) + ((value_sum - tmp * 0x23B) * 2)
        tmp2b &= M32
        rotate_parameter = (tmp2b - (((0x40004001 * tmp2b) >> 0x3D) * 0x7FFF7FFF)) & M32
        offset += 0x10
        remaining = (remaining - 0x10) & M32
        if remaining and remaining > 0xFFFFFF00:      # size not a multiple of 16
            raise ValueError("length must be a multiple of 16 (the game's routine assumes it)")


def encrypt(data: bytes, dynamic_key: int = KEYS["game"]) -> bytes:
    key1, val = file_key(dynamic_key)
    buf = bytearray(data)
    _xor_math(buf, key1, val, encrypt=True)
    _rotate(buf, val, encrypt=True)
    return bytes(buf)


def decrypt(data: bytes, dynamic_key: int = KEYS["game"]) -> bytes:
    key1, val = file_key(dynamic_key)
    buf = bytearray(data)
    _rotate(buf, val, encrypt=False)
    _xor_math(buf, key1, val, encrypt=False)
    return bytes(buf)


def _self_test() -> None:
    import json

    plain = bytes((i * 7 + 3) & 0xFF for i in range(0x400))
    for name in ("game", "slot", "system"):
        enc = encrypt(plain, KEYS[name])
        dec = decrypt(enc, KEYS[name])
        assert dec == plain, name
        print(f"{name:6s} key=0x{KEYS[name]:016X} roundtrip OK  "
              f"sha256(ct)={hashlib.sha256(enc).hexdigest()[:32]}")

    # deterministic test vectors on the real PC save length (0xCDF50)
    size = 0xCDF50
    plain = bytearray(size)
    for i in range(size):
        plain[i] = (i * 31 + 7) & 0xFF
    enc = encrypt(bytes(plain), KEYS["game"])
    print(f"\ntest vector: size={size} (0x{size:X}) encrypt(game key) -> first 32 bytes "
          f"{enc[:32].hex()}")
    print("  sha256(ciphertext) =", hashlib.sha256(enc).hexdigest())
    assert decrypt(enc, KEYS["game"]) == bytes(plain)

    # machine-readable vectors for the Android unit tests
    vectors = []
    for name, key, length, pattern in (
        ("game_0x1000", "game", 0x1000, lambda i: (i * 7 + 3) & 0xFF),
        ("slot_0x310", "slot", 0x310, lambda i: (i * 13 + 11) & 0xFF),
        ("system_0x100", "system", 0x100, lambda i: (255 - i) & 0xFF),
        ("game_real_size", "game", 0xCDF50, lambda i: (i * 31 + 7) & 0xFF),
    ):
        pt = bytes(pattern(i) for i in range(length))
        ct = encrypt(pt, KEYS[key])
        assert decrypt(ct, KEYS[key]) == pt
        vectors.append({
            "name": name,
            "dynamic_key_hex": f"0x{KEYS[key]:016X}",
            "size": length,
            "plain_sha256": hashlib.sha256(pt).hexdigest(),
            "cipher_sha256": hashlib.sha256(ct).hexdigest(),
            "cipher_first16": ct[:16].hex(),
            "cipher_last16": ct[-16:].hex(),
        })
    out = Path(__file__).with_name("cipher_test_vectors.json")
    out.write_text(json.dumps({"note": "plaintext(i) functions are described in the name",
                               "vectors": vectors}, indent=2) + "\n", encoding="utf-8")
    print("wrote", out)


if __name__ == "__main__":
    _self_test()
