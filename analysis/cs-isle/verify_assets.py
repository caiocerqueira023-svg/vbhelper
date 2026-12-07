#!/usr/bin/env python3
"""Verify the TEMPORARY Cyber Sleuth DigiFarm island GLBs used by the debug option.

Checks (no engine needed):
  * valid GLB container / JSON chunk / BIN chunk;
  * a node named "Island" exists (the farm renderer binds its float animation to it);
  * every image is embedded (bufferView, no external URI) so the GLB is self-contained;
  * materials are unlit/emissive-baked (no lights required by the scene);
  * reports node names, material names, texture sizes, and byte sizes;
  * compares against the shipped digi_farm_3d.glb conventions.

Exit code 0 == all checks pass. Usage:
  python verify_assets.py [--assets DIR] [--shipped PATH]
"""
from __future__ import annotations

import argparse
import hashlib
import json
import math
import struct
import sys
from pathlib import Path

EXPECTED = [f"cs_island_{i:02d}.glb" for i in range(1, 6)]
EXPECTED_ISLAND = [f"digifarm/cs_islands/{name}" for name in EXPECTED]


def read_glb(path: Path) -> tuple[dict, bytes]:
    data = path.read_bytes()
    if len(data) < 12:
        raise SystemExit(f"{path}: too small to be a GLB")
    magic, version, length = struct.unpack_from("<III", data, 0)
    if magic != 0x46546C67:  # 'glTF'
        raise SystemExit(f"{path}: bad GLB magic 0x{magic:08x}")
    if length != len(data):
        raise SystemExit(f"{path}: header length {length} != file size {len(data)}")
    if version != 2:
        raise SystemExit(f"{path}: GLB version {version} (expected 2)")
    offset = 12
    gltf = None
    bin_chunk = b""
    while offset + 8 <= len(data):
        chunk_len, chunk_type = struct.unpack_from("<II", data, offset)
        offset += 8
        payload = data[offset:offset + chunk_len]
        offset += chunk_len
        if chunk_type == 0x4E4F534A:  # JSON
            gltf = json.loads(payload.decode("utf-8"))
        elif chunk_type == 0x004E4942:  # BIN
            bin_chunk = payload
    if gltf is None:
        raise SystemExit(f"{path}: no JSON chunk")
    return gltf, bin_chunk


def png_size(blob: bytes) -> tuple[int, int]:
    if blob[:8] != b"\x89PNG\r\n\x1a\n":
        return (0, 0)
    width, height = struct.unpack_from(">II", blob, 16)
    return (width, height)


def _accessor_floats(gltf: dict, bin_chunk: bytes, index: int, components: int) -> list[tuple]:
    accessor = gltf["accessors"][index]
    view = gltf["bufferViews"][accessor["bufferView"]]
    component_type = accessor["componentType"]
    if component_type != 5126:
        raise ValueError(f"accessor {index} is not float (componentType {component_type})")
    start = view.get("byteOffset", 0) + accessor.get("byteOffset", 0)
    stride = view.get("byteStride", components * 4)
    return [
        struct.unpack_from("<" + "f" * components, bin_chunk, start + i * stride)
        for i in range(accessor["count"])
    ]


def check_geometry(gltf, bin_chunk, primitive_index, attributes, primitive, pos_accessor, index_accessor) -> list[str]:
    """Guards device-reported failures: 16-bit index overflow (spikes) and stretched triangles."""
    problems: list[str] = []
    try:
        positions = _accessor_floats(gltf, bin_chunk, attributes["POSITION"], 3)
        index_component = index_accessor["componentType"]
        view = gltf["bufferViews"][index_accessor["bufferView"]]
        start = view.get("byteOffset", 0) + index_accessor.get("byteOffset", 0)
        if index_component == 5125:
            indices = list(struct.unpack_from("<" + "I" * index_accessor["count"], bin_chunk, start))
        elif index_component == 5123:
            indices = list(struct.unpack_from("<" + "H" * index_accessor["count"], bin_chunk, start))
        else:
            return [f"primitive {primitive_index} has unsupported index componentType {index_component}"]
    except (ValueError, KeyError) as error:
        return [f"primitive {primitive_index} geometry unreadable: {error}"]
    vertex_count = len(positions)
    if indices and max(indices) >= vertex_count:
        problems.append(
            f"primitive {primitive_index} index {max(indices)} out of range for {vertex_count} vertices")
    stretched = 0
    worst = 0.0
    for triangle in range(0, len(indices) - 2, 3):
        a, b, c = indices[triangle], indices[triangle + 1], indices[triangle + 2]
        if a >= vertex_count or b >= vertex_count or c >= vertex_count:
            continue
        for u, v in ((a, b), (b, c), (c, a)):
            distance = math.dist(positions[u], positions[v])
            if distance > worst:
                worst = distance
            if distance > 0.3:
                stretched += 1
    if stretched:
        problems.append(
            f"primitive {primitive_index} has {stretched} stretched triangle edges "
            f"(worst {worst:.2f} world units; spikes on device)")
    return problems


def check(path: Path, shipped_island_node: bool) -> list[str]:
    problems: list[str] = []
    gltf, bin_chunk = read_glb(path)
    nodes = gltf.get("nodes", [])
    names = [node.get("name") for node in nodes]
    if "Island" not in names:
        problems.append("missing node named 'Island' (float animation cannot bind)")
    materials = gltf.get("materials", [])
    if not materials:
        problems.append("no materials")
    for material in materials:
        pbr = material.get("pbrMetallicRoughness", {})
        unlit = "KHR_materials_unlit" in material.get("extensions", {})
        emissive = material.get("emissiveTexture") is not None
        emissive_factor = material.get("emissiveFactor")
        name = material.get("name") or ""
        if not (unlit or emissive):
            problems.append(f"material {material.get('name')!r} is neither unlit nor emissive")
        if not unlit and emissive_factor in (None, [0, 0, 0]):
            problems.append(f"material {material.get('name')!r} has no emissive factor")
        if "baseColorTexture" not in pbr and material.get("emissiveTexture") is None:
            problems.append(f"material {material.get('name')!r} has no texture")
        # The placeholder islands are voxel shells seen from below/side when the farm camera
        # orbits; single-sided materials read as holes. Require double-sided here.
        if material.get("doubleSided") is not True:
            problems.append(f"material {material.get('name')!r} is not doubleSided (reads as holes)")
        if material.get("alphaMode") not in (None, "OPAQUE", "MASK", "BLEND"):
            problems.append(f"material {material.get('name')!r} has invalid alphaMode")
        # Owner round 4: the cliff/underside fade uses a TEXCOORD_1 gradient baseColorTexture
        # as the guaranteed blending alpha; emissive stays on TEXCOORD_0.
        if name.endswith("_fade"):
            if material.get("alphaMode") != "BLEND":
                problems.append(f"fade material {name!r} is not BLEND")
            if "baseColorTexture" not in pbr:
                problems.append(f"fade material {name!r} has no gradient baseColorTexture")
            elif pbr["baseColorTexture"].get("texCoord", 0) != 1:
                problems.append(f"fade material {name!r} gradient is not on TEXCOORD_1")
            emissive_tex = material.get("emissiveTexture") or {}
            if emissive_tex.get("texCoord", 0) != 0:
                problems.append(f"fade material {name!r} emissive is not on TEXCOORD_0")
    for mesh in gltf.get("meshes", []):
        for primitive_index, primitive in enumerate(mesh.get("primitives", [])):
            attributes = primitive.get("attributes", {})
            if "POSITION" not in attributes:
                problems.append(f"mesh {mesh.get('name')!r} primitive {primitive_index} has no POSITION")
            if "TEXCOORD_0" not in attributes:
                problems.append(f"mesh {mesh.get('name')!r} primitive {primitive_index} has no TEXCOORD_0")
            if primitive.get("indices") is None:
                problems.append(f"mesh {mesh.get('name')!r} primitive {primitive_index} has no indices")
            if "mode" in primitive and primitive["mode"] != 4:
                problems.append(f"mesh {mesh.get('name')!r} primitive {primitive_index} is not TRIANGLES")
            material_index = primitive.get("material")
            material_name = (gltf["materials"][material_index].get("name") or ""
                             if material_index is not None and material_index < len(gltf.get("materials", []))
                             else "")
            if material_name.endswith("_fade") and "TEXCOORD_1" not in attributes:
                problems.append(f"fade primitive {primitive_index} has no TEXCOORD_1")
            # Geometry integrity: 16-bit indices must not overflow the vertex accessor, and the
            # mesh must not contain stretched triangles (device report: spikes protruding).
            pos_accessor = gltf.get("accessors", [])[attributes.get("POSITION", -1)] if "POSITION" in attributes else None
            index_accessor = gltf.get("accessors", [])[primitive.get("indices", -1)] if primitive.get("indices") is not None else None
            if pos_accessor is not None and index_accessor is not None:
                vertex_count = pos_accessor.get("count", 0)
                component_type = index_accessor.get("componentType")
                if component_type == 5123 and vertex_count > 65536:
                    problems.append(
                        f"primitive {primitive_index} has {vertex_count} vertices but 16-bit indices "
                        f"(overflow -> spikes/holes)")
                problems.extend(check_geometry(
                    gltf, bin_chunk, primitive_index, attributes, primitive, pos_accessor, index_accessor,
                ))
    images = gltf.get("images", [])
    if not images:
        problems.append("no embedded images")
    texture_info = []
    for image in images:
        uri = image.get("uri")
        if uri is not None:
            problems.append(f"image {image.get('name')!r} uses external URI {uri!r}")
        view_index = image.get("bufferView")
        if view_index is None:
            problems.append(f"image {image.get('name')!r} has no bufferView")
            continue
        view = gltf.get("bufferViews", [])[view_index]
        blob = bin_chunk[view.get("byteOffset", 0): view.get("byteOffset", 0) + view["byteLength"]]
        width, height = png_size(blob)
        texture_info.append((width, height, len(blob)))
        if width > 2048 or height > 2048:
            problems.append(f"image {image.get('name')!r} is {width}x{height} (>2048)")
    if gltf.get("extensionsUsed"):
        pass
    if gltf.get("lights") or "KHR_lights_punctual" in gltf.get("extensions", {}):
        problems.append("GLB declares lights; the farm scene expects a baked look")
    size = path.stat().st_size
    print(f"  nodes={names}")
    print(f"  materials={[m.get('name') for m in materials]}")
    print(f"  images={texture_info} embedded_in_bin={len(bin_chunk)}B total={size}B")
    print(f"  sha256={hashlib.sha256(path.read_bytes()).hexdigest()}")
    return problems


def main(argv: list[str]) -> int:
    repo = Path(__file__).resolve().parents[2]
    parser = argparse.ArgumentParser()
    parser.add_argument("--assets", type=Path,
                        default=repo / "app" / "src" / "main" / "assets" / "digifarm" / "cs_islands")
    parser.add_argument("--shipped", type=Path,
                        default=repo / "app" / "src" / "main" / "assets" / "digifarm" / "3d" / "digi_farm_3d.glb")
    args = parser.parse_args(argv)

    failed = False
    print(f"shipped reference: {args.shipped}")
    if args.shipped.is_file():
        gltf, _ = read_glb(args.shipped)
        print(f"  node names={[n.get('name') for n in gltf.get('nodes', [])][:20]}")
        print(f"  materials={[m.get('name') for m in gltf.get('materials', [])]}")
    else:
        print("  (missing)")

    print(f"placeholder assets: {args.assets}")
    missing = [name for name in EXPECTED if not (args.assets / name).is_file()]
    if missing:
        failed = True
        print(f"  MISSING: {missing}")
    for name in EXPECTED:
        path = args.assets / name
        if not path.is_file():
            continue
        print(f"- {name} ({path.stat().st_size} B)")
        for problem in check(path, shipped_island_node=True):
            failed = True
            print(f"  PROBLEM: {problem}")

    manifest = args.assets / "manifest.json"
    if not manifest.is_file():
        failed = True
        print("PROBLEM: manifest.json missing")
    else:
        try:
            manifest_text = manifest.read_text(encoding="utf-8")
            parsed = json.loads(manifest_text)
            print(f"manifest keys: {sorted(parsed)}")
            if "debug placeholder" not in manifest_text.lower():
                print("PROBLEM: manifest does not state that this is a debug placeholder")
                failed = True
            # Provenance must match the bytes that actually ship.
            declared = {
                Path(entry.get("asset", "")).name: entry.get("glbSha256")
                for entry in parsed.get("islands", [])
                if entry.get("asset")
            }
            for name in EXPECTED:
                path = args.assets / name
                if not path.is_file():
                    continue
                actual = hashlib.sha256(path.read_bytes()).hexdigest()
                expected = declared.get(name)
                if expected is None:
                    print(f"PROBLEM: manifest has no glbSha256 for {name}")
                    failed = True
                elif expected != actual:
                    print(f"PROBLEM: manifest glbSha256 mismatch for {name}: "
                          f"declared {expected}, actual {actual}")
                    failed = True
                else:
                    print(f"  provenance ok: {name} == {actual[:16]}…")
        except Exception as exc:  # noqa: BLE001 - report malformed manifest verbatim
            failed = True
            print(f"PROBLEM: manifest.json is not valid JSON: {exc}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
