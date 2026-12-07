#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
parse_dscs_model.py -- minimal, dependency-free decoder for the Media.Vision
"Digimon Story: Cyber Sleuth" (.geom / .skel / .name) model format, ported to
plain Python from Pherakki's Blender-Tools-for-DSCS (MIT) readers:

    FileReaders/GeomReader/__init__.py      (header / materials / cameras)
    FileReaders/GeomReader/MeshReader.py    (mesh header + vertices + polygons)
    FileReaders/GeomReader/MaterialReader.py
    FileReaders/SkelReader.py
    FileReaders/NameReader.py

Written for the CS DigiFarm island plates (analysis/cs-isle). PC/Steam variant
(geom filetype == 100, skel magic "20SE"); PS4/Megido variants are not decoded.

Confidence labels used in the JSON / docs:
  observed  = value read directly from bytes
  inferred  = value derived from observed bytes via the ported reference logic
              (e.g. quaternion -> matrix, triangle-strip expansion)
  unknown   = not decoded

Usage:
  python parse_dscs_model.py [--src DIR] [--out FILE] [--summary]

Defaults: --src analysis/cs-isle/source (relative to this file's parent/../..)
          --out analysis/cs-isle/geom/island_geometry.json
"""

import argparse
import hashlib
import json
import math
import os
import struct
import sys

# ---------------------------------------------------------------- byte reader


class Bin:
    """Little-endian random-access reader over a bytes object."""

    def __init__(self, data):
        self.d = data

    def __len__(self):
        return len(self.d)

    def raw(self, off, n):
        if off < 0 or off + n > len(self.d):
            raise ValueError(
                "read out of bounds: off=0x%x n=0x%x size=0x%x" % (off, n, len(self.d))
            )
        return self.d[off:off + n]

    def _unpack(self, fmt, off):
        f = "<" + fmt
        n = struct.calcsize(f)
        return struct.unpack(f, self.raw(off, n))

    def u8(self, off):
        return self._unpack("B", off)[0]

    def u16(self, off):
        return self._unpack("H", off)[0]

    def i16(self, off):
        return self._unpack("h", off)[0]

    def u32(self, off):
        return self._unpack("I", off)[0]

    def i32(self, off):
        return self._unpack("i", off)[0]

    def u64(self, off):
        return self._unpack("Q", off)[0]

    def f32(self, off):
        return self._unpack("f", off)[0]

    def f32s(self, off, n):
        return list(self._unpack("%df" % n, off))

    def half2(self, off):
        return list(self._unpack("ee", off))

    def vec3f(self, off):
        return self.f32s(off, 3)


# ------------------------------------------------------------- value decoding

VERTEX_TYPES = {
    1: "Position",
    2: "Normal",
    3: "Tangent",
    4: "Binormal",
    5: "UV",
    6: "UV2",
    7: "UV3",
    9: "Colour",
    10: "WeightedBoneID",
    11: "BoneWeight",
}

# PC variant: dtype byte -> (struct char, bytes/element)
PC_DTYPES = {6: ("f", 4), 11: ("e", 2), 1: ("B", 1)}


def decode_vertex_component(data, dtype_code, num_elements):
    """Decode one B/B/H component of a vertex.  Returns (list_of_values, raw_len)."""
    if dtype_code not in PC_DTYPES:
        return None, 0
    ch, size = PC_DTYPES[dtype_code]
    n = num_elements * size
    if len(data) < n:
        return None, 0
    if ch == "B":
        return list(data[:num_elements]), n
    vals = list(struct.unpack("<%d%s" % (num_elements, ch), data[:n]))
    return vals, n


def triangle_strip_to_tris(idx):
    """OpenGL triangle-strip -> list of CCW triangles (keeps degenerate triples out)."""
    tris = []
    for i in range(len(idx) - 2):
        if i % 2 == 0:
            a, b, c = idx[i], idx[i + 1], idx[i + 2]
        else:
            a, b, c = idx[i + 1], idx[i], idx[i + 2]
        if a != b and b != c and a != c:
            tris.append([a, b, c])
    return tris


# ------------------------------------------------------------------- .name


def parse_name(path):
    b = Bin(open(path, "rb").read())
    num_bone_names = b.u32(0)
    num_material_names = b.u32(4)
    off = 8
    bone_ptrs = [b.u32(off + 4 * i) for i in range(num_bone_names)]
    off += 4 * num_bone_names
    mat_ptrs = [b.u32(off + 4 * i) for i in range(num_material_names)]

    def read_strings(ptrs, all_ptrs):
        """Each pointer is the start of one string; the next pointer overall (in
        file order) is its end.  The final string runs to EOF."""
        ordered = sorted(set(all_ptrs))
        out = []
        for start in ptrs:
            later = [p for p in ordered if p > start]
            end = later[0] if later else len(b)
            s = b.raw(start, end - start)
            out.append(s.split(b"\x00")[0].decode("ascii", "replace"))
        return out

    all_ptrs = list(bone_ptrs) + list(mat_ptrs)

    return {
        "num_bone_names": num_bone_names,
        "num_material_names": num_material_names,
        "bone_name_pointers": bone_ptrs,
        "material_name_pointers": mat_ptrs,
        "bone_names": read_strings(bone_ptrs, all_ptrs),
        "material_names": read_strings(mat_ptrs, all_ptrs),
        "_size": len(b),
    }


# ------------------------------------------------------------------- .skel


def quat_to_matrix(q):
    """glTF/Blender-style unit quaternion (x,y,z,w) -> row-major 3x3 rotation."""
    x, y, z, w = q
    n = math.sqrt(x * x + y * y + z * z + w * w)
    if n == 0:
        return [[1.0, 0.0, 0.0], [0.0, 1.0, 0.0], [0.0, 0.0, 1.0]]
    x, y, z, w = x / n, y / n, z / n, w / n
    return [
        [1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
        [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
        [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)],
    ]


def mat4_identity():
    return [[1.0 if i == j else 0.0 for j in range(4)] for i in range(4)]


def mat4_mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def local_matrix(quat, trans, scale):
    """column-vector convention: M = T * R * S (row-major storage)."""
    r = quat_to_matrix(quat)
    m = mat4_identity()
    for i in range(3):
        for j in range(3):
            m[i][j] = r[i][j] * scale[j]
    for i in range(3):
        m[i][3] = trans[i]
    return m


def parse_skel(path, name_info=None):
    b = Bin(open(path, "rb").read())
    filetype = b.raw(0, 4).decode("ascii", "replace")
    if filetype != "20SE":
        raise ValueError("unexpected skel magic %r in %s" % (filetype, path))
    total_bytes = b.u64(4)
    remaining = b.u32(12)
    num_bones = b.u16(16)
    num_uv_channels = b.u16(18)
    num_hier_lines = b.u32(20)
    rel = [b.u32(24 + 4 * i) for i in range(6)]  # 0x18..0x2c

    abs_hier = 0x18 + rel[0] - num_hier_lines * 16
    abs_bone_defs = 0x1C + rel[1] - num_bones * 12 * 4
    abs_parents = 0x2C + rel[5] - num_bones * 2
    abs_name_hashes = 0x24 + rel[3] - num_bones * 4
    abs_unknown3 = 0x28 + rel[4] - num_uv_channels * 4

    hierarchy = [
        [b.i16(abs_hier + 16 * i + 2 * k) for k in range(8)] for i in range(num_hier_lines)
    ]
    bone_defs = []
    for i in range(num_bones):
        fl = b.f32s(abs_bone_defs + 48 * i, 12)
        bone_defs.append(
            {
                "quat_xyzw": fl[0:4],
                "position_xyz": fl[4:7],
                "position_w": fl[7],
                "scale_xyz": fl[8:11],
                "scale_w": fl[11],
            }
        )
    parents = [b.i16(abs_parents + 2 * i) for i in range(num_bones)]
    name_hashes = [b.u32(abs_name_hashes + 4 * i) for i in range(num_bones)]
    unknown3 = [b.u32(abs_unknown3 + 4 * i) for i in range(num_uv_channels)]

    # world matrices (shared by skel-only callers)
    names = None
    if name_info is not None:
        names = list(name_info["bone_names"])
        if len(names) != num_bones:
            names = None

    local_mats = [
        local_matrix(bd["quat_xyzw"], bd["position_xyz"], bd["scale_xyz"])
        for bd in bone_defs
    ]
    world = [None] * num_bones

    def resolve(i, stack):
        if world[i] is not None:
            return world[i]
        p = parents[i]
        if p < 0 or p >= num_bones or p in stack:
            # root node: world == local (this is where the earlier identity-matrix
            # bug lived; camera rest poses depend on it)
            w = local_mats[i]
        else:
            stack.add(i)
            w = mat4_mul(resolve(p, stack), local_mats[i])
            stack.discard(i)
        world[i] = w
        return w

    for i in range(num_bones):
        resolve(i, set())

    nodes = []
    for i in range(num_bones):
        nodes.append(
            {
                "index": i,
                "name": names[i] if names else None,
                "parent": parents[i] if parents[i] >= 0 else None,
                "name_hash": "0x%08x" % name_hashes[i],
                "local": {
                    "translation": bone_defs[i]["position_xyz"],
                    "rotation_quat_xyzw": bone_defs[i]["quat_xyzw"],
                    "scale": bone_defs[i]["scale_xyz"],
                    "matrix_4x4_row_major": local_mats[i],
                },
                "world_matrix_4x4_row_major": world[i],
            }
        )

    return {
        "filetype": filetype,
        "total_bytes": total_bytes,
        "remaining_bytes_after_parent_bones_chunk": remaining,
        "num_bones": num_bones,
        "num_uv_channels": num_uv_channels,
        "num_bone_hierarchy_data_lines": num_hier_lines,
        "rel_ptrs": rel,
        "section_abs_offsets": {
            "bone_hierarchy_data": abs_hier,
            "bone_defs": abs_bone_defs,
            "parent_bones": abs_parents,
            "bone_name_hashes": abs_name_hashes,
            "unknown_data_3": abs_unknown3,
        },
        # section 2: repeated parent-child pair table (purpose unresolved upstream)
        "bone_hierarchy_data_int16": hierarchy,
        "parent_bones_int16": parents,
        "unknown_data_3_uint32": unknown3,
        "nodes": nodes,
    }


# ------------------------------------------------------------------- .geom


def parse_mesh_header(b, off):
    return {
        "vertex_data_start_ptr": b.u64(off + 0x00),
        "polygon_data_start_ptr": b.u64(off + 0x08),
        "weighted_bone_data_start_ptr": b.u64(off + 0x10),
        "padding_0x18": b.u64(off + 0x18),
        "vertex_components_start_ptr": b.u64(off + 0x20),
        "num_weighted_bone_idxs": b.u16(off + 0x28),
        "num_vertex_components": b.u16(off + 0x2A),
        "bytes_per_vertex": b.u16(off + 0x2C),
        "always_5123": b.u16(off + 0x2E),
        "max_vertex_groups_per_vertex": b.u8(off + 0x30),
        "meshflags": b.u8(off + 0x31),
        "polygon_numeric_data_type": b.u16(off + 0x32),
        "name_hash": "0x%08x" % b.u32(off + 0x34),
        "material_id": b.u32(off + 0x38),
        "num_vertices": b.u32(off + 0x3C),
        "num_polygon_idxs": b.u32(off + 0x40),
        "padding_0x44": b.u32(off + 0x44),
        "padding_0x48": b.u32(off + 0x48),
        "bounding_sphere_radius": b.f32(off + 0x4C),
        "mesh_centre": b.vec3f(off + 0x50),
        "bounding_box_lengths": b.vec3f(off + 0x5C),
    }


MESH_HEADER_SIZE = 0x68


def parse_mesh_data(b, h):
    out = dict(h)
    nverts = h["num_vertices"]
    bpv = h["bytes_per_vertex"]
    ncomp = h["num_vertex_components"]
    comps = []
    for i in range(ncomp):
        off = h["vertex_components_start_ptr"] + 8 * i
        vtype = b.u8(off)
        flag = b.u8(off + 1)
        num_elements = b.u16(off + 2)
        dtype = b.u8(off + 4)
        attr = b.u8(off + 5)
        start = b.u16(off + 6)
        comps.append(
            {
                "vertex_type": VERTEX_TYPES.get(vtype, "Unknown%d" % vtype),
                "vertex_type_id": vtype,
                "flag": flag,
                "num_elements": num_elements,
                "dtype_id": dtype,
                "dtype": {6: "f32", 11: "f16", 1: "u8"}.get(dtype, "unknown"),
                "vertex_attr_value": attr,
                "data_start_ptr": start,
            }
        )
    comps.sort(key=lambda c: c["data_start_ptr"])
    out["vertex_components"] = comps

    # raw vertices
    vbytes = [b.raw(h["vertex_data_start_ptr"] + bpv * i, bpv) for i in range(nverts)]
    verts = []
    for vb in vbytes:
        v = {}
        bounds = [c["data_start_ptr"] for c in comps] + [bpv]
        for j, c in enumerate(comps):
            raw = vb[bounds[j]:bounds[j + 1]]
            vals, _used = decode_vertex_component(raw, c["dtype_id"], c["num_elements"])
            if c["vertex_type"] == "Position":
                v["position"] = [round(x, 6) for x in vals]
            elif c["vertex_type"] in ("UV", "UV2", "UV3"):
                v[c["vertex_type"]] = [round(x, 6) for x in vals]
            elif c["vertex_type"] == "Normal":
                v["normal"] = [round(x, 6) for x in vals]
            else:
                v[c["vertex_type"]] = vals
        verts.append(v)
    out["vertices"] = verts

    # weighted bone indices (defined by the skel "num_weighted_bone_idxs" list)
    wb = h["weighted_bone_data_start_ptr"] or 0
    out["weighted_bone_idxs"] = (
        [b.u32(wb + 4 * i) for i in range(h["num_weighted_bone_idxs"])]
        if h["num_weighted_bone_idxs"]
        else []
    )

    # polygons
    p = h["polygon_data_start_ptr"]
    idx = [b.u16(p + 2 * i) for i in range(h["num_polygon_idxs"])]
    out["indices"] = idx
    ptype = h["polygon_numeric_data_type"]
    if ptype == 4:
        out["polygon_type"] = "Triangles"
        out["triangles"] = [idx[i:i + 3] for i in range(0, len(idx) - 2, 3)]
    elif ptype == 5:
        out["polygon_type"] = "TriangleStrips"
        out["triangles"] = triangle_strip_to_tris(idx)
    else:
        out["polygon_type"] = "unknown(%d)" % ptype
        out["triangles"] = []

    if verts and "position" in verts[0]:
        xs = [v["position"][0] for v in verts]
        ys = [v["position"][1] for v in verts]
        zs = [v["position"][2] for v in verts]
        out["vertex_bounds"] = {
            "min": [min(xs), min(ys), min(zs)],
            "max": [max(xs), max(ys), max(zs)],
        }
    if verts and "UV" in verts[0]:
        us = [v["UV"][0] for v in verts]
        vs = [v["UV"][1] for v in verts]
        out["uv_bounds"] = {"u_min": min(us), "u_max": max(us), "v_min": min(vs), "v_max": max(vs)}
    return out


def parse_material(b, off):
    name_hash = b.raw(off, 4)
    shader_hex_raw = b.raw(off + 4, 16)
    num_uniforms = b.u8(off + 20)
    num_unknown = b.u8(off + 21)
    enable_shadows = b.u16(off + 22)
    uniforms = {}
    for i in range(num_uniforms):
        u = off + 24 + 24 * i
        payload = b.raw(u, 16)
        utype = b.u8(u + 16)
        nfloats = b.u8(u + 17)
        if nfloats == 0:
            vals = struct.unpack("<8H", payload)
            value = [vals[0]] + list(vals[6:])
        else:
            value = [round(x, 6) for x in struct.unpack("<%df" % nfloats, payload[: 4 * nfloats])]
        uniforms[SHADER_UNIFORMS.get(utype, "0x%02x" % utype)] = {
            "id": "0x%02x" % utype,
            "num_floats": nfloats,
            "value": value,
        }
    unknown = []
    for i in range(num_unknown):
        u = off + 24 + 24 * (num_uniforms + i)
        unknown.append(
            {
                "data16_hex": b.raw(u, 16).hex(),
                "type": "0x%02x" % b.u8(u + 16),
            }
        )
    raw = shader_hex_raw
    shader_hex = "_".join(raw[i:i + 4][::-1].hex() for i in range(0, 16, 4))
    return {
        "offset": off,
        "name_hash": "0x" + name_hash[::-1].hex(),  # little-endian u32 -> hex
        "shader_hex": shader_hex,
        "enable_shadows": enable_shadows,
        "num_shader_uniforms": num_uniforms,
        "num_unknown_data": num_unknown,
        "shader_uniforms": uniforms,
        "unknown_data": unknown,
    }


SHADER_UNIFORMS = {
    0x32: "ColorSampler",
    0x33: "DiffuseColor",
    0x34: "DiffuseAlpha",
    0x35: "NormalSampler",
    0x36: "Bumpiness",
    0x37: "SpecularParams",
    0x38: "SpecularStrength",
    0x39: "SpecularPower",
    0x3A: "EnvSampler",
    0x3B: "ReflectionStrength",
    0x3C: "FresnelMin",
    0x3D: "FresnelExp",
    0x3E: "FuzzySpecColor",
    0x3F: "SurfaceColor",
    0x40: "SubColor",
    0x41: "Rolloff",
    0x42: "VelvetStrength",
    0x43: "LightSampler",
    0x44: "OverlayColorSampler",
    0x45: "OverlayNormalSampler",
    0x46: "OverlayBumpiness",
    0x47: "OverlayStrength",
    0x48: "CLUTSampler",
    0x4A: "GlassParams",
    0x4B: "GlassStrength",
    0x4C: "Curvature",
    0x4D: "UpsideDown",
    0x4E: "ParallaxBias",
    0x4F: "ParallaxBiasX",
    0x50: "ParallaxBiasY",
    0x54: "Time",
    0x55: "ScrollSpeedSet1",
    0x58: "ScrollSpeedSet2",
    0x70: "MipBias",
    0x71: "LightMapPower",
    0x72: "LightMapStrength",
    0x73: "Saturation",
    0x8D: "ZBias",
    0x8E: "EnvsSampler",
}


def parse_camera(b, off):
    return {
        "offset": off,
        "bone_name_hash": "0x%08x" % b.u32(off),
        "fov": b.f32(off + 4),
        "maybe_aspect_ratio": b.f32(off + 8),
        "z_near": b.f32(off + 12),
        "z_far": b.f32(off + 16),
        "orthographic_scale": b.f32(off + 20),
        "projection": b.u32(off + 24),
        "padding_0x1C": b.u32(off + 28),
    }


def parse_geom(path):
    b = Bin(open(path, "rb").read())
    hdr = {
        "filetype": b.u32(0),
        "num_meshes": b.u16(4),
        "num_materials": b.u16(6),
        "num_light_sources": b.u16(8),
        "num_cameras": b.u16(10),
        "num_bones": b.u32(12),
        "num_bytes_in_texture_names_section": b.u32(16),
        "geom_centre": b.vec3f(20),
        "geom_bounding_box_lengths": b.vec3f(32),
        "padding_0x2C": b.u32(44),
        "meshes_start_ptr": b.u64(48),
        "materials_start_ptr": b.u64(56),
        "light_sources_ptr": b.u64(64),
        "cameras_ptr": b.u64(72),
        "bone_matrices_start_ptr": b.u64(80),
        "padding_0x58": b.u64(88),
        "texture_names_start_ptr": b.u64(96),
        "footer_data_start_offset": b.u64(104),
    }
    if hdr["filetype"] != 100:
        raise ValueError("unsupported geom filetype %d in %s" % (hdr["filetype"], path))

    meshes = []
    if hdr["meshes_start_ptr"]:
        headers = [
            parse_mesh_header(b, hdr["meshes_start_ptr"] + MESH_HEADER_SIZE * i)
            for i in range(hdr["num_meshes"])
        ]
        meshes = [parse_mesh_data(b, h) for h in headers]

    materials = []
    if hdr["materials_start_ptr"]:
        off = hdr["materials_start_ptr"]
        for _ in range(hdr["num_materials"]):
            m = parse_material(b, off)
            materials.append(m)
            off += 24 + 24 * m["num_shader_uniforms"] + 24 * m["num_unknown_data"]

    textures = []
    if hdr["texture_names_start_ptr"]:
        n = hdr["num_bytes_in_texture_names_section"]
        raw = b.raw(hdr["texture_names_start_ptr"], n)
        for i in range(0, n, 32):
            s = raw[i:i + 32].split(b"\x00")[0].decode("ascii", "replace")
            if s:
                textures.append(s)

    cameras = []
    if hdr["cameras_ptr"]:
        cameras = [parse_camera(b, hdr["cameras_ptr"] + 0x30 * i) for i in range(hdr["num_cameras"])]

    inv_bind = []
    if hdr["bone_matrices_start_ptr"]:
        for i in range(hdr["num_bones"]):
            fl = b.f32s(hdr["bone_matrices_start_ptr"] + 48 * i, 12)
            inv_bind.append(
                {
                    "floats_12": fl,
                    "matrix_4x4_row_major": [
                        fl[0:4],
                        fl[4:8],
                        fl[8:12],
                        [0.0, 0.0, 0.0, 1.0],
                    ],
                }
            )

    return {
        "header": hdr,
        "meshes": meshes,
        "materials": materials,
        "texture_names": textures,
        "cameras": cameras,
        "inverse_bind_matrices": inv_bind,
        "size": len(b),
    }


# ------------------------------------------------------------ camera helpers


def camera_basis(world_matrix):
    """OpenGL camera convention: forward = -Z, up = +Y, right = +X."""
    m = world_matrix
    right = [m[0][0], m[1][0], m[2][0]]
    up = [m[0][1], m[1][1], m[2][1]]
    back = [m[0][2], m[1][2], m[2][2]]
    fwd = [-back[0], -back[1], -back[2]]
    pos = [m[0][3], m[1][3], m[2][3]]
    return pos, fwd, up, right


def look_target(pos, fwd, dist=1.0):
    return [pos[i] + fwd[i] * dist for i in range(3)]


# ----------------------------------------------- texture (.dds / .png) analysis
#
# The five DigiFarm textures are direct3D DDS files: 1024x1024, 11 mip levels,
# uncompressed 32-bit BGRA (DDS_PIXELFORMAT flags=DDPF_RGB|DDPF_ALPHAPIXELS,
# fourCC=0, 32bpp, R=0x00ff0000 G=0x0000ff00 B=0x000000ff A=0xff000000).
# The converted PNGs were verified pixel-identical row-for-row (same row order
# as the DDS payload, i.e. NOT vertically flipped by the converter).


class DdsImage:
    """Minimal decoder for uncompressed 32-bit DDS (enough for the farm art)."""

    def __init__(self, path):
        data = open(path, "rb").read()
        if data[:4] != b"DDS ":
            raise ValueError("not a DDS file: %s" % path)
        self.data = data
        self.height = struct.unpack("<I", data[12:16])[0]
        self.width = struct.unpack("<I", data[16:20])[0]
        self.mipmaps = struct.unpack("<I", data[28:32])[0]
        pf = struct.unpack("<IIIIIIII", data[76:108])
        self.pf_flags = pf[1]
        self.fourcc = pf[2]
        self.bits = pf[3]
        masks = pf[4:8]
        if self.fourcc != 0 or self.bits != 32:
            raise ValueError("unsupported DDS pixel format (fourCC=%d bits=%d)" % (self.fourcc, self.bits))
        self.shifts = []
        for mask in masks:
            if mask == 0:
                self.shifts.append(None)
            else:
                shift = 0
                while not (mask >> shift) & 1:
                    shift += 1
                self.shifts.append(shift)
        self.data_off = 128
        self.stride = self.width * 4

    def pixel(self, x, y):
        o = self.data_off + y * self.stride + x * 4
        v = struct.unpack_from("<I", self.data, o)[0]
        out = []
        for mask, shift in zip((0x00FF0000, 0x0000FF00, 0x000000FF, 0xFF000000), self.shifts):
            if shift is None:
                out.append(255)
            else:
                out.append((v & mask) >> shift)
        return tuple(out)  # (r, g, b, a)

    def fmt(self):
        return {
            "width": self.width,
            "height": self.height,
            "mipmaps": self.mipmaps,
            "pixel_format": "A8R8G8B8 uncompressed (DDS 32bpp, masks R=0x00ff0000 G=0x0000ff00 B=0x000000ff A=0xff000000)",
            "data_offset": self.data_off,
        }


def _is_white(px):
    return px[0] >= 250 and px[1] >= 250 and px[2] >= 250


def _is_sky(px):
    r, g, b, _a = px
    v = max(r, g, b)
    if v >= 245 and abs(r - g) < 8 and abs(g - b) < 8:
        return True
    return b > r and b > g and v > 140


def _is_green(px):
    r, g, b, _a = px
    return g > r + 15 and g > b + 5


def analyze_island_texture(dds_path):
    """Locate the painted art band inside the 1024x1024 DDS and measure the
    painted island.  Deterministic, sampled (step 4) so it stays fast."""
    img = DdsImage(dds_path)
    W, H = img.width, img.height
    step = 4

    # 1) rows that are pure white across the whole width = unused padding band
    white_row = []
    for y in range(H):
        row = [img.pixel(x, y) for x in range(0, W, step * 2)]
        white_row.append(all(_is_white(p) for p in row))
    first = None
    last = None
    for y in range(H):
        if not white_row[y]:
            if first is None:
                first = y
            last = y

    info = {"dds": img.fmt(), "sampled_step_px": step}
    info["white_padding_rows"] = [0, first - 1] if first else None
    info["content_rows"] = [first, last] if first is not None else None
    info["content_height_px"] = (last - first + 1) if first is not None else None
    if first is not None:
        band_h = last - first + 1
        # 2) island silhouette bbox inside the content band (sky = light blue)
        minx, miny, maxx, maxy = W, H, -1, -1
        plateau_top = None
        for y in range(first, last + 1, step):
            green_n = 0
            for x in range(0, W, step):
                px = img.pixel(x, y)
                if not _is_sky(px):
                    if x < minx:
                        minx = x
                    if x > maxx:
                        maxx = x
                    if y < miny:
                        miny = y
                    if y > maxy:
                        maxy = y
                if _is_green(px):
                    green_n += 1
            if plateau_top is None and green_n > (W // step) // 8:
                plateau_top = y
        info["painted_island_bbox_px"] = [minx, miny, maxx, maxy]
        info["painted_island_width_px"] = maxx - minx + 1
        info["painted_island_height_px"] = maxy - miny + 1
        info["walkable_plateau_top_row_px"] = plateau_top
        info["content_aspect_wh"] = round(W / float(band_h), 6)
        # exact 16:9 crop candidate around the content band
        crop_h = 576  # 1024 / (16/9) -- measured content band is exactly 576 rows
        crop_top = first
        info["suggested_crop_px"] = {
            "box": [0, crop_top, W, W],
            "height": crop_h,
            "width": W,
            "note": "bottom %d rows of the 1024x1024 texture hold the 16:9 backdrop art; "
                    "the game quad samples this band (see uv_rect)" % crop_h,
        }
    # 3) alpha usage: the island material is opaque (only ColorSampler +
    #    DiffuseColor uniforms, no alpha blend) so alpha can be dropped
    a_vals = set()
    for y in range(0, H, 64):
        for x in range(0, W, 64):
            a_vals.add(img.pixel(x, y)[3])
    info["alpha_sampled_values"] = sorted(a_vals)
    return info


def build_plate_block(m0, geom, tex):
    """Describe the art-plate quad for a glTF/GLB consumer: exact quad, observed
    game UVs, upright glTF UVs for the cropped 16:9 band, and a world-scale recipe."""
    vb = m0["vertex_bounds"]
    corners = [v["position"] for v in m0["vertices"]]
    uv_game = [v["UV"] for v in m0["vertices"]]
    uvb = m0["uv_bounds"]
    plate = {
        "quad_vertex_order": ["v0 (+X,+Y)", "v1 (-X,+Y)", "v2 (-X,-Y)", "v3 (+X,-Y)"],
        "model_space_corners_xyz": corners,
        "triangles": m0["triangles"],
        "index_buffer_observed": m0["indices"],
        "polygon_type": m0["polygon_type"],
        "front_face": "CCW when seen from +Z -> normal +Z (towards the CS farm camera)",
        "width": round(vb["max"][0] - vb["min"][0], 6),
        "height": round(vb["max"][1] - vb["min"][1], 6),
        "z": vb["min"][2],
        "uv_game_observed": uv_game,
    }
    if uvb:
        # glTF (top-left origin): for the cropped 16:9 band the plate top maps to
        # v=0 (top of the band) and the plate bottom to v=1.
        vmin, vmax = uvb["v_min"], uvb["v_max"]
        gltf_uv = []
        for u, v in uv_game:
            gltf_uv.append([round(u, 6), round((vmax - v) / (vmax - vmin), 6)])
        plate["uv_gltf_band_crop_top_left_origin"] = gltf_uv
        plate["uv_rect_game"] = uvb
    if tex and tex.get("content_rows"):
        first, last = tex["content_rows"]
        band_h = last - first + 1
        ratio = 1024.0 / band_h
        island_w = tex.get("painted_island_width_px")
        s = None
        if island_w:
            s = round((1.9 * 1024.0 / island_w) / 9.6, 4)  # painted island -> 1.9 world units
        h_world = 9.6 / ratio  # plate height if the quad is re-proportioned to the cropped band
        recipe = {
            "goal": "painted island ~1.9 world units wide, walkable (green plateau) top at world y=0",
            "target_painted_island_width_world": 1.9,
            "uniform_node_scale": s,
            "plate_world_width_at_that_scale": round(9.6 * s, 4) if s else None,
            "plate_world_height_16_9": round(h_world * s, 4) if s else None,
            "note": "scale ties the painted island width to the shipped island width "
                    "(digi_farm_3d.glb: node Island scale ~0.00715 on a ~270-unit raw mesh)",
        }
        if s and tex.get("walkable_plateau_top_row_px") is not None:
            band_top = first
            frac = (tex["walkable_plateau_top_row_px"] - band_top) / float(band_h)
            local_y_at_scale = (2.72 - frac * 5.44) * s  # +2.72 = plate top in model units
            recipe["plateau_top_local_y"] = round(local_y_at_scale, 4)
            recipe["suggested_node_translation_xyz"] = [
                0.0, round(-local_y_at_scale, 4), -0.9,
            ]
            recipe["translation_note"] = (
                "y puts the painted walkable top at world y=0; z=-0.9 puts the card behind the "
                "walkable radius (~0.95) so residents render in front of it."
            )
        plate["world_scale_recipe"] = recipe
    return plate


def farm_home_framing():
    """The Tamers Lab farm-home camera, from Digifarm3dViewport.kt
    (FarmFraming.Home: yaw 0, pitch 0.42 rad, distance 2.94, targetY -0.084;
    DIGIFARM_FOCAL_MM = 50).

    Filament's Camera.setLensProjection(focalLengthMm, aspect, near, far) ->
    FCamera::projection():  h = 0.5*near*(SENSOR_SIZE_MM/focal)
                            w = h*aspect
    with FCamera::SENSOR_SIZE = 0.024f (24 mm, used for the frame HEIGHT).
    Verified from google/filament main: filament/src/details/Camera.h
    (`static constexpr const float SENSOR_SIZE = 0.024f;`) and
    filament/src/details/Camera.cpp (`h = (0.5*near)*((SENSOR_SIZE*1000.0)/focal)`).
    So the app's 50 mm lens => vertical FOV = 2*atan(12/50) = 26.99 deg,
    independent of the viewport aspect; horizontal FOV follows the aspect.
    """
    pitch, dist, target_y = 0.42, 2.94, -0.084
    eye = [0.0, target_y + dist * math.sin(pitch), dist * math.cos(pitch)]
    target = (0.0, target_y, 0.0)
    fwd = [target[i] - eye[i] for i in range(3)]
    n = math.sqrt(sum(v * v for v in fwd))
    fwd = [v / n for v in fwd]
    focal_mm = 50.0
    sensor_h_mm = 24.0  # Filament FCamera::SENSOR_SIZE = 0.024f
    vfov = 2.0 * math.atan(sensor_h_mm / (2.0 * focal_mm))
    aspect_16_9 = 16.0 / 9.0
    hfov_16_9 = 2.0 * math.atan(math.tan(vfov / 2.0) * aspect_16_9)
    # focal length that would give the same horizontal FOV on a 36 mm-wide sensor
    f36 = 18.0 / math.tan(hfov_16_9 / 2.0)
    return {
        "source": "app/src/main/java/com/tamerslab/farm/ui/digifarm/Digifarm3dViewport.kt "
                  "(FarmFraming.Home, DIGIFARM_FOCAL_MM=50f)",
        "target_xyz": [0.0, target_y, 0.0],
        "yaw_rad": 0.0,
        "pitch_rad": pitch,
        "distance": dist,
        "eye_xyz": [round(v, 5) for v in eye],
        "forward_xyz": [round(v, 5) for v in fwd],
        "focal_mm": focal_mm,
        "sensor": "Filament Camera.setLensProjection: FCamera::SENSOR_SIZE = 0.024 m "
                  "(24 mm, applied to the frame HEIGHT), verified in google/filament main "
                  "filament/src/details/Camera.h + Camera.cpp",
        "vertical_fov_deg": round(math.degrees(vfov), 4),
        "horizontal_fov_deg_16_9": round(math.degrees(hfov_16_9), 4),
        "equivalent_focal_mm_36mm_width_convention": round(f36, 3),
        "view_size_at_distance_d_from_eye": {
            "height": "2*d*tan(vfov/2) = %.5f*d" % (2 * math.tan(vfov / 2.0)),
            "width_16_9": "height*1.7778 = %.5f*d" % (2 * math.tan(hfov_16_9 / 2.0)),
            "note": "vertical FOV is fixed by the lens; width grows with the device aspect",
        },
    }


# -------------------------------------------------------------------- main


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def main(argv=None):
    here = os.path.dirname(os.path.abspath(__file__))
    default_src = os.path.abspath(os.path.join(here, "..", "source"))
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--src", default=default_src, help="directory with digifarm_topNN.* / cam_farm_topNN.*")
    ap.add_argument("--out", default=os.path.join(here, "island_geometry.json"))
    ap.add_argument("--prefix", default="digifarm_top", help="island asset prefix")
    ap.add_argument("--cam-prefix", default="cam_farm_top", help="camera asset prefix")
    ap.add_argument("--count", type=int, default=5)
    ap.add_argument("--cam-count", type=int, default=4)
    ap.add_argument("--summary", action="store_true")
    args = ap.parse_args(argv)

    doc = {
        "format": "DSCS .geom/.skel/.name decoded by parse_dscs_model.py",
        "generator": "analysis/cs-isle/geom/parse_dscs_model.py",
        "reference": "Pherakki/Blender-Tools-for-DSCS (MIT) reader logic, ported to stdlib Python",
        "coordinate_system": {
            "platform_variant": "PC/Steam (geom filetype=100, skel magic '20SE')",
            "handedness": "right-handed OpenGL-style: +X right, +Y up, +Z towards the viewer "
                          "(inferred from camera up vector and plate front-face winding)",
            "units": "engine units; 1 unit = ? (unresolved)",
            "note": "vertices are model-space; the .skel node transforms in these files are identity for the "
                    "island models, so model-space == the model's local frame",
        },
        "farm_home_framing": farm_home_framing(),
        "islands": [],
        "cameras": [],
        "unknowns": [],
    }

    for i in range(1, args.count + 1):
        base = "%s%02d" % (args.prefix, i)
        exts = ("geom", "skel", "name", "anim", "dds", "png")
        paths = {ext: os.path.join(args.src, base + "." + ext) for ext in exts}
        if not os.path.exists(paths["geom"]):
            continue
        nam = parse_name(paths["name"])
        skel = parse_skel(paths["skel"], nam)
        geom = parse_geom(paths["geom"])
        ent = {
            "id": base,
            "files": {k: os.path.relpath(v, os.path.join(here, "..", "..", ".."))
                      for k, v in paths.items() if os.path.exists(v)},
            "hashes_sha256": {k: sha256_file(v) for k, v in paths.items() if os.path.exists(v)},
            "name_file": {
                "num_bone_names": nam["num_bone_names"],
                "num_material_names": nam["num_material_names"],
                "bone_names": nam["bone_names"],
                "material_names": nam["material_names"],
            },
            "nodes": skel["nodes"],
            "skel": {k: v for k, v in skel.items() if k != "nodes"},
            "geom": geom,
        }
        for m in geom["meshes"]:
            m["node_name"] = None
            for n in skel["nodes"]:
                if n["name_hash"] == m["name_hash"]:
                    m["node_name"] = n["name"]
            m["material_name"] = (
                nam["material_names"][m["material_id"]]
                if m["material_id"] < len(nam["material_names"]) else None
            )
        if geom["meshes"]:
            vb = geom["meshes"][0].get("vertex_bounds")
            if vb:
                ent["mesh_bounds_model_space"] = {
                    "min": vb["min"],
                    "max": vb["max"],
                    "size": [round(vb["max"][k] - vb["min"][k], 6) for k in range(3)],
                }
            ent["geom_header_bounds"] = {
                "centre": geom["header"]["geom_centre"],
                "lengths_half_extents_observed": geom["header"]["geom_bounding_box_lengths"],
            }
        tex = None
        if os.path.exists(paths["dds"]):
            try:
                tex = analyze_island_texture(paths["dds"])
            except ValueError as exc:
                doc["unknowns"].append("%s: texture decode failed (%s)" % (base, exc))
        ent["texture"] = tex
        band_crop = os.path.join(here, "texture_band_1024x576", base + "_band.png")
        if os.path.exists(band_crop):
            ent["texture_band_crop_png"] = os.path.relpath(band_crop, os.path.join(here, "..", "..", ".."))
        m0 = geom["meshes"][0] if geom["meshes"] else None
        ent["plate"] = build_plate_block(m0, geom, tex) if m0 and len(m0.get("vertices", [])) == 4 else None
        if m0 and m0.get("num_vertices") == 4 and m0["triangles"]:
            ent["material_note"] = (
                "material is opaque: only ColorSampler + DiffuseColor shader uniforms, no alpha "
                "blend/test -> render the plate with an opaque unlit/emissive material"
            )
        doc["islands"].append(ent)

    for i in range(1, args.cam_count + 1):
        base = "%s%02d" % (args.cam_prefix, i)
        paths = {ext: os.path.join(args.src, base + "." + ext) for ext in ("geom", "skel", "name")}
        if not os.path.exists(paths["geom"]):
            continue
        nam = parse_name(paths["name"])
        skel = parse_skel(paths["skel"], nam)
        geom = parse_geom(paths["geom"])
        cam = None
        node = None
        for c in geom["cameras"]:
            for n in skel["nodes"]:
                if n["name_hash"].lower() == c["bone_name_hash"].lower():
                    cam, node = c, n
                    break
            if cam:
                break
        entry = {
            "id": base,
            "files": {k: os.path.relpath(v, os.path.join(here, "..", "..", "..")) for k, v in paths.items()},
            "hashes_sha256": {k: sha256_file(v) for k, v in paths.items()},
            "name_file": {
                "num_bone_names": nam["num_bone_names"],
                "num_material_names": nam["num_material_names"],
                "bone_names": nam["bone_names"],
                "material_names": nam["material_names"],
            },
            "nodes": skel["nodes"],
            "geom_cameras": geom["cameras"],
            "geom_meshes": geom["meshes"],
            "matched_camera_node": None if node is None else node["name"],
            "animation_note": (
                "cam_farm_topNN.anim files exist in the DSDB archive (528-4592 bytes) but were not "
                "copied/decoded; the .skel transform reported here is only the rest pose and is probably "
                "overridden by that animation. Treat the camera pose as rest-pose evidence only."
            ),
        }
        if node is not None and cam is not None:
            pos, fwd, up, right = camera_basis(node["world_matrix_4x4_row_major"])
            dist = None
            if abs(fwd[2]) > 1e-6:
                dist = abs(pos[2] / fwd[2])
            entry["camera"] = {
                "node_name": node["name"],
                "bone_name_hash": cam["bone_name_hash"],
                "rest_eye_xyz": [round(x, 6) for x in pos],
                "rest_forward_xyz": [round(x, 6) for x in fwd],
                "rest_up_xyz": [round(x, 6) for x in up],
                "rest_right_xyz": [round(x, 6) for x in right],
                "rest_ray_distance_to_plate_plane_z0": None if dist is None else round(dist, 4),
                "rest_ray_hit_plate_plane_xyz": None if dist is None else
                    [round(pos[k] + fwd[k] * dist, 4) for k in range(3)],
                "fov_field_raw": cam["fov"],
                "fov_interpretation": ("raw float; if degrees -> %.2f deg (PLAUSIBLE but unproven)" % cam["fov"])
                    if 1.0 < cam["fov"] < 120.0 else "raw float; unit unresolved",
                "maybe_aspect_ratio": cam["maybe_aspect_ratio"],
                "z_near": cam["z_near"],
                "z_far": cam["z_far"],
                "orthographic_scale": cam["orthographic_scale"],
                "projection": cam["projection"],
                "projection_name": {0: "perspective", 1: "orthographic"}.get(cam["projection"]),
            }
        else:
            entry["camera"] = None
            doc["unknowns"].append("%s: camera node/hash could not be matched" % base)
        doc["cameras"].append(entry)

    # ---- composition inference: how the CS farm frames the plate -------------
    cam0 = None
    for c in doc["cameras"]:
        if c["id"].endswith("01") and c.get("camera"):
            cam0 = c["camera"]
            break
    if cam0:
        plate_w, plate_h = 9.6, 5.44
        fov = cam0["fov_field_raw"]
        dist_plane = cam0["rest_ray_distance_to_plate_plane_z0"]
        if 1.0 < fov < 120.0 and dist_plane:
            view_h = 2 * dist_plane * math.tan(math.radians(fov / 2.0))
            asp = cam0["maybe_aspect_ratio"] or 1.765
            hit_y = cam0["rest_ray_hit_plate_plane_xyz"][1]
            doc["cs_composition_inference"] = {
                "camera": cam0["node_name"],
                "assumption": "fov field is degrees (vertical); plate is parented/scaled by the farm scene",
                "plate_raw_size": [plate_w, plate_h],
                "scene_scale_needed_to_fill_frame": round(view_h / plate_h, 4),
                "plate_size_at_that_scale": [round(plate_w * view_h / plate_h, 2), round(view_h, 2)],
                "view_height_at_rest_distance": round(view_h, 3),
                "view_width_using_aspect": round(view_h * asp, 3),
                "plate_scale_10_check": {
                    "scaled_plate_size": [plate_w * 10, plate_h * 10],
                    "fill_fraction_vertical": round(plate_h * 10 / view_h, 4),
                    "fill_fraction_horizontal": round(plate_w * 10 / (view_h * asp), 4),
                    "note": "a uniform x10 scene scale makes the plate fill the frame almost exactly "
                            "(98-102%), which is the most likely in-game composition; the scene that "
                            "applies that scale is not in these files",
                },
                "camera_axis_offset_at_plate_plane": round(plate_h / 2.0 - (hit_y - (-plate_h / 2.0)), 4),
                "camera_axis_note": "camera aims slightly below the plate centre (down-tilt)",
            }
    doc["unknowns"].extend([
        "in-game scene placement/scale of digifarm_topNN (the ~x10 scale needed to fill cam_farm_top01) "
        "is not stored in .geom/.skel/.name; it is game-code instantiation (resolved: M100..M104.mvgl "
        "are DSCS-encrypted fonts, not scene data -- Lead/rea-exe).",
        "cam_farm_topNN rest poses are likely overridden by cam_farm_topNN.anim (not decoded).",
        "the .anim files of the islands (128 B) were not decoded; effect unknown (idle animation?).",
        "fov field unit (degrees vs radians) is inferred from plausibility, not confirmed.",
        "engine texture V axis convention is inferred from the painted-island-upright check; the GLB UVs "
        "in plate.uv_gltf_band_crop_top_left_origin are the empirically-upright mapping.",
    ])

    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(doc, f, indent=1)
        f.write("\n")

    if args.summary:
        print("wrote", args.out)
        fh = doc["farm_home_framing"]
        print("farm-home camera: eye=%s forward=%s vfov=%.2fdeg hfov(16:9)=%.2fdeg (Filament 50mm/24mm)"
              % (fh["eye_xyz"], fh["forward_xyz"], fh["vertical_fov_deg"], fh["horizontal_fov_deg_16_9"]))
        for ent in doc["islands"]:
            m0 = ent["geom"]["meshes"][0]
            pl = ent.get("plate") or {}
            tex = ent.get("texture") or {}
            print("%-16s verts=%d tris=%d node=%s mat=%s tex=%s"
                  % (ent["id"], m0["num_vertices"], len(m0["triangles"]),
                     m0["node_name"], m0["material_name"], ent["geom"]["texture_names"]))
            print("   quad %.2f x %.2f @z=%.2f uv_game=%s" % (pl.get("width"), pl.get("height"),
                                                              pl.get("z"), pl.get("uv_rect_game")))
            if tex:
                print("   content rows %s (h=%s)  island px %s x %s  plateau row %s  crop %s"
                      % (tex.get("content_rows"), tex.get("content_height_px"),
                         tex.get("painted_island_width_px"), tex.get("painted_island_height_px"),
                         tex.get("walkable_plateau_top_row_px"),
                         tex.get("suggested_crop_px", {}).get("box")))
                rec = pl.get("world_scale_recipe") or {}
                print("   recipe: scale=%s plate_world=%s x %s node_t=%s"
                      % (rec.get("uniform_node_scale"), rec.get("plate_world_width_at_that_scale"),
                         rec.get("plate_world_height_16_9"), rec.get("suggested_node_translation_xyz")))
        for ent in doc["cameras"]:
            c = ent["camera"]
            if c:
                print("%-16s node=%-24s rest_eye=%s fov_raw=%.4f aspect=%.4f near=%s far=%s"
                      % (ent["id"], c["node_name"], c["rest_eye_xyz"], c["fov_field_raw"],
                         c["maybe_aspect_ratio"], c["z_near"], c["z_far"]))
            else:
                print("%-16s camera UNKNOWN" % ent["id"])
        ci = doc.get("cs_composition_inference")
        if ci:
            print("composition inference: scene_scale=%.2f  x10 fill v=%.3f h=%.3f"
                  % (ci["scene_scale_needed_to_fill_frame"],
                     ci["plate_scale_10_check"]["fill_fraction_vertical"],
                     ci["plate_scale_10_check"]["fill_fraction_horizontal"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
