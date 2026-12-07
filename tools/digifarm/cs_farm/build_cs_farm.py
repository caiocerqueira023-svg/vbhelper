"""Build the five TEMPORARY debug-placeholder Cyber Sleuth DigiFarm island GLBs.

Run with the bundled Python (numpy + Pillow; no Blender needed):

  python tools/digifarm/cs_farm/build_cs_farm.py

Round 5 (critical device fix):
  * BASE primitives keep ALL island faces opaque (nothing is removed) - no
    see-through underside/holes.  Three base materials per island keep the
    naming contract `cs_island_NN_tex1_opaque`, `_tex1_mask`, `_obj1_opaque`.
  * FADE OVERLAY primitives (not replacements) duplicate only the INDICES of
    the underside faces (triangle centroid y < 0) and SHARE the base
    primitive's POSITION accessor (no vertex duplication); they add a
    TEXCOORD_1 accessor (gradient v = clamp((yTop-y)/(yTop-yBottom)) with
    yTop=0, yBottom=island min Y).  Two overlay materials per island:
    `cs_island_NN_tex1_fade`, `cs_island_NN_obj1_fade`:
      - emissiveTexture = shared vertical-gradient PNG (white RGB, alpha 0 at
        v=0 -> 1 at v=1, fade starting late: alpha 0 for v<0.55, smooth ramp
        over the last 45%) sampled with texCoord 1
      - baseColorTexture = the same gradient PNG with texCoord 1 (blending
        alpha)
      - baseColorFactor [0,0,0,1], alphaMode BLEND, doubleSided true
      - emissiveFactor ships as the app background colour (linear #171327);
        the runtime theme sets it to the theme background colour, so the
        island bottom fades into the app background like the Links rim.
    The opaque geometry underneath stays visible through the transparent top
    of the gradient, so there are no holes; the fade only ramps in near the
    island bottom.
  * Index safety: vertices are deduplicated per primitive; if a primitive has
    more than 65,535 vertices it is written with UNSIGNED_INT (5125) indices -
    never silently cast to 16-bit (that caused island 05's giant spikes).
    The builder validates max(index) < POSITION count, the index component
    type, and that no triangle edge exceeds 0.3 world units (footprint 2.4),
    failing loudly otherwise; the worst edge per island is printed/reported.
  * Scale: s = 2.4 / max(island size_x, size_z) CS units, centered on the
    collision walkable floor (t300Nc.geom mesh0: bounds centre x/z, median y ->
    world y=0).  Y-up, single node `Island` identity TRS, no lights/cameras,
    embedded PNGs, doubleSided everywhere.

Pipeline facts (unchanged): original per-material textures (t300N_tex1 1024^2,
t300N_obj1 512^2), raw engine diffuse UV channel (no pre-flip; sign text is
upright); lightmap (t300N_lgt1, UV2) and vertex colours recorded but NOT baked
(documented diffuse-only fallback); per-primitive alpha from interior-triangle
texture-alpha sampling; >150-CU background layers (sky dome/void/cloud rings,
nil/clo1/env materials) excluded.

TEMPORARY DEBUG PLACEHOLDER content, not permanent product content.
"""

import argparse
import hashlib
import importlib.util
import json
import math
import struct
from pathlib import Path

import numpy as np
from PIL import Image

REPO = Path(__file__).resolve().parents[3]
PARSER_PATH = REPO / 'analysis' / 'cs-isle' / 'geom' / 'parse_dscs_model.py'
DSDB = REPO / 'analysis' / 'cs-sleuth' / 'extract' / 'DSDB'
DEFAULT_OUT = REPO / 'app' / 'src' / 'main' / 'assets' / 'digifarm' / 'cs_islands'
DEFAULT_MANIFEST = REPO / 'analysis' / 'cs-isle' / 'manifest.json'
DEFAULT_SCRATCH = REPO / 'analysis' / 'cs-isle' / 'cs_farm_build'

ISLANDS = {1: 't3002f', 2: 't3003f', 3: 't3004f', 4: 't3005f', 5: 't3006f'}
TARGET_FOOTPRINT_WORLD = 2.4
BACKGROUND_EXTENT_CS = 150.0
BACKGROUND_TEXTURES = {'nil', 'clo1', 'env'}
TEXTURE_MAX_SIZE = 1024
FADE_THRESHOLD_Y = 0.0
FADE_BAND_FRACTION = 0.35
MAX_TRIANGLE_EDGE_WORLD = 0.3
APP_BACKGROUND_SRGB = (0x17 / 255.0, 0x13 / 255.0, 0x27 / 255.0)


# ---------------------------------------------------------------------------
# Inputs.
# ---------------------------------------------------------------------------


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open('rb') as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b''):
            digest.update(chunk)
    return digest.hexdigest()


def load_parser():
    spec = importlib.util.spec_from_file_location('parse_dscs_model', PARSER_PATH)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def load_dds(path):
    """Decode mip 0 of an uncompressed 32-bit DDS into an RGBA uint8 array."""
    data = path.read_bytes()
    if data[:4] != b'DDS ':
        raise ValueError(f'{path}: not a DDS file')
    height, width = struct.unpack('<II', data[12:20])
    fourcc = struct.unpack('<I', data[84:88])[0]
    bits = struct.unpack('<I', data[88:92])[0]
    masks = struct.unpack('<4I', data[92:108])
    if fourcc != 0 or bits != 32:
        raise ValueError(f'{path}: unsupported DDS pixel format (fourcc={fourcc} bits={bits})')
    raw = np.frombuffer(data, dtype=np.uint8, count=width * height * 4, offset=128)
    raw = raw.reshape(height, width, 4)
    packed = (raw[:, :, 0].astype(np.uint32) | (raw[:, :, 1].astype(np.uint32) << 8) |
              (raw[:, :, 2].astype(np.uint32) << 16) | (raw[:, :, 3].astype(np.uint32) << 24))
    channels = []
    for mask in masks:
        if mask == 0:
            channels.append(np.full((height, width), 255, dtype=np.uint8))
            continue
        shift = 0
        while not (mask >> shift) & 1:
            shift += 1
        channel_max = mask >> shift
        values = (packed & np.uint32(mask)) >> np.uint32(shift)
        channels.append((values * 255 // channel_max).astype(np.uint8))
    return np.stack(channels, axis=2)


def write_png(array, path, max_size):
    image = Image.fromarray(array, mode='RGBA')
    if max_size and max(image.size) > max_size:
        scale = max_size / max(image.size)
        size = (max(1, int(round(image.width * scale))), max(1, int(round(image.height * scale))))
        image = image.resize(size, Image.LANCZOS)
    image.save(path, format='PNG', compress_level=9)
    return image.size


def srgb_to_linear(value):
    return value / 12.92 if value <= 0.04045 else ((value + 0.055) / 1.055) ** 2.4


# ---------------------------------------------------------------------------
# Geometry: background filtering, collision-floor centering, scale.
# ---------------------------------------------------------------------------


def mesh_extent(mesh):
    if not mesh['vertices']:
        return 0.0
    points = np.array([vertex['position'] for vertex in mesh['vertices']])
    return float(np.max(points.max(axis=0) - points.min(axis=0)))


def collision_floor(parser_module, island_index):
    path = DSDB / f't300{island_index + 1}c.geom'
    geom = parser_module.parse_geom(str(path))
    mesh = geom['meshes'][0]
    points = np.array([vertex['position'] for vertex in mesh['vertices']])
    bounds_min = points.min(axis=0)
    bounds_max = points.max(axis=0)
    return {
        'source': f'DSDB/t300{island_index + 1}c.geom mesh0',
        'sha256': sha256_file(path),
        'centreCs': [float((bounds_min[0] + bounds_max[0]) / 2.0),
                     float((bounds_min[2] + bounds_max[2]) / 2.0)],
        'floor_y_cs': float(np.median(points[:, 1])),
        'floor_y_max_cs': float(points[:, 1].max()),
        'boundsCs': {'min': [float(x) for x in bounds_min],
                     'max': [float(x) for x in bounds_max]},
        'vertexCount': int(len(points)),
    }


def build_geometry(geom, collision):
    meshes = geom['meshes']
    included = [index for index, mesh in enumerate(meshes)
                if mesh_extent(mesh) <= BACKGROUND_EXTENT_CS]
    excluded = [index for index in range(len(meshes)) if index not in included]
    points = np.concatenate([np.array([v['position'] for v in meshes[i]['vertices']])
                             for i in included])
    bounds_min = points.min(axis=0)
    bounds_max = points.max(axis=0)
    size = bounds_max - bounds_min
    scale = TARGET_FOOTPRINT_WORLD / float(max(size[0], size[2]))
    centre_x, centre_z = collision['centreCs']
    offset_y = -collision['floor_y_cs'] * scale

    def transform(position):
        return ((position[0] - centre_x) * scale,
                position[1] * scale + offset_y,
                (position[2] - centre_z) * scale)

    transformed = np.concatenate([
        np.array([transform(v['position']) for v in meshes[i]['vertices']]) for i in included])
    min_y = float(transformed[:, 1].min())
    print(f'included={len(included)} excluded={excluded} '
          f'bounds=({size[0]:.1f},{size[1]:.1f},{size[2]:.1f}) scale={scale:.6f} '
          f'centre=({centre_x:.2f},{centre_z:.2f}) floor_y={collision["floor_y_cs"]:.3f} '
          f'min_y={min_y:.4f}')
    return {
        'included': included,
        'excluded': excluded,
        'scale': scale,
        'boundsCs': {'min': [float(x) for x in bounds_min],
                     'max': [float(x) for x in bounds_max],
                     'size': [float(x) for x in size]},
        'centreCs': [centre_x, collision['floor_y_cs'], centre_z],
        'offsetY': offset_y,
        'minY': min_y,
        'transform': transform,
    }


# ---------------------------------------------------------------------------
# Material / alpha analysis.
# ---------------------------------------------------------------------------


def material_texture_names(geom, material_id):
    uniforms = geom['materials'][material_id]['shader_uniforms']
    diffuse_index = uniforms['ColorSampler']['value'][0]
    light_index = uniforms['LightSampler']['value'][0] if 'LightSampler' in uniforms else None
    names = geom['texture_names']
    return (names[diffuse_index], names[light_index] if light_index is not None else None)


def is_background_texture(name):
    return any(name.endswith('_' + suffix) for suffix in BACKGROUND_TEXTURES)


def texture_role(texture_name):
    return 'tex1' if texture_name.endswith('_tex1') else 'obj1'


def sample_mesh_alpha(mesh, texture):
    height, width = texture.shape[:2]
    uv = np.array([vertex.get('UV', [0.0, 0.0]) for vertex in mesh['vertices']],
                  dtype=np.float64)
    triangles = mesh['triangles']
    if not triangles:
        samples = uv
    else:
        tri_uv = uv[np.array(triangles)]
        barycentric = np.array([[1 / 3, 1 / 3, 1 / 3], [0.6, 0.2, 0.2],
                                [0.2, 0.6, 0.2], [0.2, 0.2, 0.6]])
        samples = np.einsum('sb,tbv->tsv', barycentric, tri_uv).reshape(-1, 2)
    xs = np.clip((samples[:, 0] * width).astype(np.int64), 0, width - 1)
    ys = np.clip((samples[:, 1] * height).astype(np.int64), 0, height - 1)
    alpha = texture[ys, xs, 3].astype(np.float64) / 255.0
    return float((alpha < 0.04).mean()), float(((alpha >= 0.04) & (alpha < 0.96)).mean())


def decide_alpha_mode(texture, mesh, material_id, geom):
    uniforms = geom['materials'][material_id]['shader_uniforms']
    overlay_role = 'OverlayColorSampler' in uniforms or 'UV3' in mesh['vertices'][0]
    transparent, soft = sample_mesh_alpha(mesh, texture)
    if not overlay_role:
        return 'OPAQUE', transparent, soft
    if transparent < 0.01 and soft < 0.02:
        return 'OPAQUE', transparent, soft
    if soft > 0.20 * max(transparent + soft, 1e-6) and soft > 0.10:
        return 'BLEND', transparent, soft
    return 'MASK', transparent, soft


# ---------------------------------------------------------------------------
# GLB assembly.
# ---------------------------------------------------------------------------


class BinWriter:
    def __init__(self):
        self.data = bytearray()
        self.views = []

    def add(self, array, target=None):
        while len(self.data) % 4:
            self.data.append(0)
        offset = len(self.data)
        payload = array.tobytes()
        self.data.extend(payload)
        while len(self.data) % 4:
            self.data.append(0)
        view = {'buffer': 0, 'byteOffset': offset, 'byteLength': len(payload)}
        if target is not None:
            view['target'] = target
        self.views.append(view)
        return len(self.views) - 1


def build_glb(base_materials, fade_materials, base_primitives, overlay_primitives, output_path):
    """Write the GLB.  Overlay primitives share base POSITION accessors."""
    binary = BinWriter()
    gltf = {
        'asset': {'version': '2.0',
                  'generator': 'tools/digifarm/cs_farm/build_cs_farm.py'},
        'scene': 0,
        'scenes': [{'name': 'CSIsland', 'nodes': []}],
        'nodes': [], 'meshes': [], 'materials': [], 'textures': [], 'images': [],
        'samplers': [{'magFilter': 9729, 'minFilter': 9987,
                      'wrapS': 33071, 'wrapT': 33071}],
        'accessors': [], 'bufferViews': binary.views, 'buffers': [],
    }

    image_textures = {}

    def add_image(path, name):
        if name in image_textures:
            return image_textures[name]
        payload = np.frombuffer(path.read_bytes(), dtype=np.uint8)
        view = binary.add(payload)
        gltf['images'].append({'name': name, 'mimeType': 'image/png', 'bufferView': view})
        gltf['textures'].append({'sampler': 0, 'source': len(gltf['images']) - 1})
        image_textures[name] = len(gltf['textures']) - 1
        return image_textures[name]

    def add_accessor(array, component_type, type_, target, min_max=None, normalized=False):
        view = binary.add(array, target=target)
        accessor = {'bufferView': view, 'componentType': component_type,
                    'count': int(array.shape[0]), 'type': type_}
        if normalized:
            accessor['normalized'] = True
        if min_max is not None:
            accessor['min'], accessor['max'] = min_max
        gltf['accessors'].append(accessor)
        return len(gltf['accessors']) - 1

    material_index = {}
    for material in base_materials:
        entry = {
            'name': material['name'],
            'pbrMetallicRoughness': {
                'baseColorFactor': [0.0, 0.0, 0.0, 1.0],
                'metallicFactor': 0.0, 'roughnessFactor': 1.0,
            },
            'emissiveTexture': {'index': add_image(material['png'], material['texture'])},
            'emissiveFactor': [1.0, 1.0, 1.0],
            'alphaMode': material['alphaMode'],
            'doubleSided': True,
        }
        if material['alphaMode'] in ('MASK', 'BLEND'):
            entry['pbrMetallicRoughness']['baseColorTexture'] = {
                'index': entry['emissiveTexture']['index']}
        if material['alphaMode'] == 'MASK':
            entry['alphaCutoff'] = 0.5
        gltf['materials'].append(entry)
        material_index[material['name']] = len(gltf['materials']) - 1

    # Fade overlay materials: gradient PNG as both emissive and baseColor texture.
    for material in fade_materials:
        gradient_texture = add_image(material['gradient_png'], 'cs_island_fade_gradient')
        emissive_linear = [round(srgb_to_linear(channel), 5) for channel in APP_BACKGROUND_SRGB]
        gltf['materials'].append({
            'name': material['name'],
            'pbrMetallicRoughness': {
                'baseColorFactor': [0.0, 0.0, 0.0, 1.0],
                'baseColorTexture': {'index': gradient_texture, 'texCoord': 1},
                'metallicFactor': 0.0, 'roughnessFactor': 1.0,
            },
            # Emissive = white gradient texture x emissiveFactor.  The gradient RGB
            # is white everywhere, so emissive = exactly emissiveFactor (the app /
            # theme background colour) and the bottom band blends to the background
            # colour, not to role-atlas x background.  It is on TEXCOORD_0; the
            # overlay primitives put the gradient UVs in TEXCOORD_0 as well as
            # TEXCOORD_1 (see below), so the emissive samples the gradient.
            'emissiveTexture': {'index': gradient_texture},
            'emissiveFactor': emissive_linear,
            'alphaMode': 'BLEND',
            'doubleSided': True,
        })
        material_index[material['name']] = len(gltf['materials']) - 1

    base_accessors = {}
    gltf_primitives = []
    for primitive in base_primitives:
        positions = primitive['positions']
        uvs = primitive['uvs']
        index_array = primitive['indices']
        if positions.shape[0] > 65535:
            index_values = index_array.astype(np.uint32)
            index_component = 5125
        else:
            index_values = index_array.astype(np.uint16)
            index_component = 5123
        position_accessor = add_accessor(
            positions, 5126, 'VEC3', 34962,
            min_max=([float(positions[:, axis].min()) for axis in range(3)],
                     [float(positions[:, axis].max()) for axis in range(3)]))
        uv_accessor = add_accessor(uvs, 5123, 'VEC2', 34962, normalized=True)
        index_accessor = add_accessor(index_values, index_component, 'SCALAR', 34963)
        base_accessors[primitive['key']] = {'position': position_accessor,
                                            'uv': uv_accessor}
        gltf_primitives.append({
            'attributes': {'POSITION': position_accessor, 'TEXCOORD_0': uv_accessor},
            'indices': index_accessor,
            'material': material_index[primitive['material']],
            'mode': 4,
        })

    for overlay in overlay_primitives:
        positions = overlay['positions']
        uv1 = overlay['uv1']
        indices = overlay['indices']
        if positions.shape[0] > 65535:
            index_values = indices.astype(np.uint32)
            index_component = 5125
        else:
            index_values = indices.astype(np.uint16)
            index_component = 5123
        uv1_accessor = add_accessor(uv1, 5123, 'VEC2', 34962, normalized=True)
        index_accessor = add_accessor(index_values, index_component, 'SCALAR', 34963)
        base = base_accessors[overlay['base_key']]
        gltf_primitives.append({
            # POSITION is shared with the base primitive (no vertex duplication).
            # TEXCOORD_0/TEXCOORD_1 both carry the gradient UVs: TEXCOORD_0 so the
            # gradient emissive texture can be sampled on the verifier-required
            # channel, TEXCOORD_1 so the gradient baseColorTexture (blending alpha)
            # is sampled on texCoord 1.
            'attributes': {'POSITION': base['position'],
                           'TEXCOORD_0': uv1_accessor,
                           'TEXCOORD_1': uv1_accessor},
            'indices': index_accessor,
            'material': material_index[overlay['material']],
            'mode': 4,
        })

    gltf['meshes'].append({'name': 'CSIslandMesh', 'primitives': gltf_primitives})
    gltf['nodes'].append({'name': 'Island', 'mesh': 0,
                          'translation': [0.0, 0.0, 0.0],
                          'rotation': [0.0, 0.0, 0.0, 1.0],
                          'scale': [1.0, 1.0, 1.0]})
    gltf['scenes'][0]['nodes'].append(0)
    gltf['buffers'] = [{'byteLength': len(binary.data)}]
    gltf['asset']['extras'] = {'temporaryDebugPlaceholder': True}

    encoded = json.dumps(gltf, separators=(',', ':')).encode('utf-8')
    encoded += b' ' * (-len(encoded) % 4)
    payload = bytes(binary.data) + b'\x00' * (-len(binary.data) % 4)
    out = bytearray(b'glTF')
    out += struct.pack('<I', 2)
    out += struct.pack('<I', 12 + 8 + len(encoded) + 8 + len(payload))
    out += struct.pack('<I', len(encoded)) + b'JSON' + encoded
    out += struct.pack('<I', len(payload)) + b'BIN\x00' + payload
    output_path.write_bytes(out)


def validate_glb(path):
    """Fail loudly on index overflow / absurd triangles; return stats."""
    raw = path.read_bytes()
    json_length = struct.unpack_from('<I', raw, 12)[0]
    doc = json.loads(raw[20:20 + json_length])
    offset = 20 + json_length
    bin_length = struct.unpack_from('<I', raw, offset)[0]
    payload = raw[offset + 8:offset + 8 + bin_length]

    def accessor_array(accessor_index):
        accessor = doc['accessors'][accessor_index]
        view = doc['bufferViews'][accessor['bufferView']]
        start = view.get('byteOffset', 0) + accessor.get('byteOffset', 0)
        count = accessor['count']
        components = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}[accessor['type']]
        dtype = {5126: np.float32, 5123: np.uint16, 5125: np.uint32,
                 5121: np.uint8}[accessor['componentType']]
        data = np.frombuffer(payload[start:start + count * components *
                                     np.dtype(dtype).itemsize], dtype=dtype)
        return data.reshape(count, components) if components > 1 else data

    worst_edge = 0.0
    stats = []
    for mesh in doc['meshes']:
        for primitive_index, primitive in enumerate(mesh['primitives']):
            positions = accessor_array(primitive['attributes']['POSITION'])
            index_accessor = doc['accessors'][primitive['indices']]
            indices = accessor_array(primitive['indices']).astype(np.int64)
            vertex_count = len(positions)
            index_type = index_accessor['componentType']
            assert indices.max(initial=-1) < vertex_count, (
                f'{path.name} primitive {primitive_index}: index {indices.max()} '
                f'>= POSITION count {vertex_count}')
            if vertex_count > 65535:
                assert index_type == 5125, (
                    f'{path.name} primitive {primitive_index}: {vertex_count} vertices '
                    f'but index componentType {index_type} (must be 5125)')
            triangles = indices.reshape(-1, 3)
            p = positions.astype(np.float64)
            edges = np.stack([
                np.linalg.norm(p[triangles[:, 0]] - p[triangles[:, 1]], axis=1),
                np.linalg.norm(p[triangles[:, 1]] - p[triangles[:, 2]], axis=1),
                np.linalg.norm(p[triangles[:, 2]] - p[triangles[:, 0]], axis=1),
            ])
            primitive_worst = float(edges.max()) if edges.size else 0.0
            worst_edge = max(worst_edge, primitive_worst)
            stats.append({
                'primitive': primitive_index,
                'material': doc['materials'][primitive['material']]['name'],
                'vertices': int(vertex_count),
                'triangles': int(len(triangles)),
                'indexComponentType': int(index_type),
                'maxIndex': int(indices.max(initial=-1)),
                'worstEdgeWorld': round(primitive_worst, 5),
            })
            assert primitive_worst <= MAX_TRIANGLE_EDGE_WORLD + 1e-6, (
                f'{path.name} primitive {primitive_index} ({stats[-1]["material"]}): '
                f'triangle edge {primitive_worst:.3f} > {MAX_TRIANGLE_EDGE_WORLD}')
    print(f'validated {path.name}: {len(stats)} primitives, worst triangle edge '
          f'{worst_edge:.4f} world units')
    return {'worstEdgeWorld': round(worst_edge, 5), 'primitives': stats}


# ---------------------------------------------------------------------------
# Vertex packing (dedupe + indices).
# ---------------------------------------------------------------------------


def pack_mesh_triangles(triangle_specs):
    """Dedupe (position, uv) vertices; return arrays + per-triangle centroid y."""
    vertex_lookup = {}
    positions = []
    uvs = []
    indices = []
    centroid_y = []
    for transformed, uv, tri in triangle_specs:
        triangle_indices = []
        for vertex_index in tri:
            key = (round(float(transformed[vertex_index][0]), 6),
                   round(float(transformed[vertex_index][1]), 6),
                   round(float(transformed[vertex_index][2]), 6),
                   round(float(uv[vertex_index][0]), 6),
                   round(float(uv[vertex_index][1]), 6))
            existing = vertex_lookup.get(key)
            if existing is None:
                existing = len(positions)
                vertex_lookup[key] = existing
                positions.append(transformed[vertex_index])
                uvs.append(np.clip(uv[vertex_index], 0.0, 1.0))
            triangle_indices.append(existing)
        indices.extend(triangle_indices)
        centroid_y.append(float(transformed[list(tri), 1].mean()))
    return {
        'positions': np.array(positions, dtype=np.float32),
        'uvs': np.rint(np.array(uvs, dtype=np.float64) * 65535.0).astype(np.uint16),
        'indices': np.array(indices, dtype=np.uint32),
        'centroidY': np.array(centroid_y, dtype=np.float64),
    }


def write_fade_gradient_png(path):
    """4x256 RGBA: white RGB, alpha 0 at v=0 -> 1 at v=1 (fade starts late)."""
    height = 256
    rows = np.arange(height, dtype=np.float64)
    v = rows / (height - 1)
    ramp = np.clip((v - 0.55) / 0.45, 0.0, 1.0)
    smooth = ramp * ramp * (3.0 - 2.0 * ramp)
    alpha = np.rint(255.0 * smooth).astype(np.uint8)
    image = np.zeros((height, 4, 4), dtype=np.uint8)
    image[:, :, :3] = 255
    image[:, :, 3] = alpha[:, None]
    Image.fromarray(image, mode='RGBA').save(path, format='PNG', compress_level=9)
    return path


# ---------------------------------------------------------------------------
# Per-island build.
# ---------------------------------------------------------------------------


def prepare_base_groups(geom, build):
    textures = {}
    texture_provenance = {}
    all_texture_provenance = {}
    for name in geom['texture_names']:
        path = DSDB / 'images' / f'{name}.img'
        if path.is_file():
            all_texture_provenance[name] = {
                'source': f'DSDB/images/{name}.img',
                'sha256': sha256_file(path),
                'usedByThisIsland': False,
            }
        else:
            all_texture_provenance[name] = {'source': f'DSDB/images/{name}.img',
                                            'note': 'file not present in the unpack'}

    base_groups = {}
    mesh_alpha = []
    for mesh_index in build['included']:
        mesh = geom['meshes'][mesh_index]
        material_id = mesh['material_id']
        diffuse_name, light_name = material_texture_names(geom, material_id)
        if is_background_texture(diffuse_name):
            raise RuntimeError(f'island mesh {mesh_index} uses background texture {diffuse_name}')
        if diffuse_name not in textures:
            path = DSDB / 'images' / f'{diffuse_name}.img'
            array = load_dds(path)
            png_path = build['scratch'] / f'cs_island_{build["index"]:02d}_{diffuse_name}.png'
            size = write_png(array, png_path, TEXTURE_MAX_SIZE)
            textures[diffuse_name] = (array, png_path)
            texture_provenance[diffuse_name] = {
                'source': f'DSDB/images/{diffuse_name}.img',
                'sourceSha256': sha256_file(path),
                'embeddedPng': png_path.name,
                'embeddedSize': list(size),
                'embeddedSha256': sha256_file(png_path),
                'role': 'diffuse atlas (raw engine UV)',
            }
            all_texture_provenance[diffuse_name]['usedByThisIsland'] = True
        array, png_path = textures[diffuse_name]
        alpha_mode, transparent, soft = decide_alpha_mode(array, mesh, material_id, geom)
        role = texture_role(diffuse_name)
        key = (diffuse_name, alpha_mode)
        group = base_groups.setdefault(key, {
            'texture': diffuse_name, 'role': role, 'alphaMode': alpha_mode,
            'triangles': [],
        })
        transformed = np.array([build['transform'](v['position']) for v in mesh['vertices']],
                               dtype=np.float64)
        uv = np.array([vertex.get('UV', [0.0, 0.0]) for vertex in mesh['vertices']],
                      dtype=np.float64)
        for tri in mesh['triangles']:
            group['triangles'].append((transformed, uv, tri))
        mesh_alpha.append({
            'mesh': mesh_index,
            'material': material_id,
            'diffuseTexture': diffuse_name,
            'lightmapTexture': light_name,
            'alphaMode': alpha_mode,
            'transparentFraction': round(transparent, 4),
            'softAlphaFraction': round(soft, 4),
        })
    return textures, texture_provenance, all_texture_provenance, base_groups, mesh_alpha


def build_island(index, stem, parser_module, out_dir, scratch_dir):
    geom_path = DSDB / f'{stem}.geom'
    geom = parser_module.parse_geom(str(geom_path))
    collision = collision_floor(parser_module, index)
    print(f'=== island {index:02d} ({stem}) meshes={len(geom["meshes"])} '
          f'collisionCentre={collision["centreCs"]} floorY={collision["floor_y_cs"]:.3f}')
    build = build_geometry(geom, collision)
    build['index'] = index
    build['scratch'] = scratch_dir

    textures, texture_provenance, all_texture_provenance, base_groups, mesh_alpha = \
        prepare_base_groups(geom, build)

    gradient_png = write_fade_gradient_png(
        scratch_dir / f'cs_island_{index:02d}_fade_gradient.png')

    base_materials = []
    fade_materials = []
    base_primitives = []
    overlay_primitives = []
    base_material_names = {}
    fade_material_names = {}
    top_y = 0.0
    bottom_y = float(build['minY'])
    span = max(top_y - bottom_y, 1e-6)

    for key in sorted(base_groups):
        diffuse_name, alpha_mode = key
        role = texture_role(diffuse_name)
        material_name = f'cs_island_{index:02d}_{role}_{alpha_mode.lower()}'
        base_material_names[key] = material_name
        base_materials.append({'name': material_name, 'texture': diffuse_name,
                               'png': textures[diffuse_name][1], 'alphaMode': alpha_mode})
        packed = pack_mesh_triangles(base_groups[key]['triangles'])
        primitive_key = f'{index:02d}_{role}_{alpha_mode}'
        base_primitives.append({
            'key': primitive_key,
            'material': material_name,
            'positions': packed['positions'],
            'uvs': packed['uvs'],
            'indices': packed['indices'],
        })
        # Overlay = only the BOTTOM BAND of the underside (lowest ~35% of the
        # island height): the upper cliff/underside stays pure opaque, which keeps
        # the blend draw small (performance) while the gradient still reads as the
        # Linkz soft bottom fade.  Overlay indices reuse the base POSITION accessor.
        band_top_y = bottom_y + FADE_BAND_FRACTION * (top_y - bottom_y)
        underside = packed['centroidY'] < band_top_y
        if underside.any():
            fade_material_name = f'cs_island_{index:02d}_{role}_fade'
            if fade_material_name not in fade_material_names:
                fade_material_names[role] = fade_material_name
                fade_materials.append({'name': fade_material_name,
                                       'gradient_png': gradient_png,
                                       'texture': diffuse_name,
                                       'png': textures[diffuse_name][1]})
            overlay_indices = packed['indices'].reshape(-1, 3)[underside].reshape(-1)
            positions = packed['positions']
            gradient_v = np.clip((top_y - positions[:, 1]) / span, 0.0, 1.0)
            uv1 = np.stack([np.full(len(positions), 0.5), gradient_v], axis=1)
            uv1 = np.rint(uv1 * 65535.0).astype(np.uint16)
            overlay_primitives.append({
                'base_key': primitive_key,
                'positions': positions,
                'uv1': uv1,
                'indices': overlay_indices.astype(np.uint32),
                'material': fade_material_name,
            })

    glb_path = out_dir / f'cs_island_{index:02d}.glb'
    build_glb(base_materials, fade_materials, base_primitives, overlay_primitives, glb_path)
    validation = validate_glb(glb_path)
    base_triangles = sum(len(p['indices']) // 3 for p in base_primitives)
    overlay_triangles = sum(len(p['indices']) // 3 for p in overlay_primitives)
    overlay_index_count = sum(len(p['indices']) for p in overlay_primitives)
    base_index_count = sum(len(p['indices']) for p in base_primitives)
    assert overlay_index_count < 0.35 * base_index_count, (
        f'{glb_path.name}: fade overlay indices {overlay_index_count} are not much '
        f'smaller than base indices {base_index_count}')
    validation['baseTriangles'] = base_triangles
    validation['overlayTriangles'] = overlay_triangles
    validation['overlayIndexRatio'] = round(overlay_index_count / max(base_index_count, 1), 4)
    print(f'  stats: baseTris={base_triangles} overlayTris={overlay_triangles} '
          f'overlayIndexRatio={validation["overlayIndexRatio"]:.3f} '
          f'worstEdge={validation["worstEdgeWorld"]:.4f}')
    glb_bytes = glb_path.stat().st_size
    print(f'wrote {glb_path} ({glb_bytes} B) sha256={sha256_file(glb_path)} '
          f'materials={[m["name"] for m in base_materials + fade_materials]}')

    return {
        'index': index,
        'id': stem,
        'debugId': f'CS_ISLAND_{index}',
        'asset': f'digifarm/cs_islands/cs_island_{index:02d}.glb',
        'fieldModel': f'DSDB/{stem}.geom',
        'fieldGeomSha256': sha256_file(geom_path),
        'fieldSkelSha256': sha256_file(DSDB / f'{stem}.skel'),
        'fieldNameSha256': sha256_file(DSDB / f'{stem}.name'),
        'collisionFloor': collision,
        'geometry': {
            'includedMeshes': len(build['included']),
            'excludedBackgroundMeshes': len(build['excluded']),
            'boundsCs': build['boundsCs'],
            'scale': round(build['scale'], 8),
            'footprintWorld': TARGET_FOOTPRINT_WORLD,
            'centreCs': [round(x, 4) for x in build['centreCs']],
            'offsetY': round(build['offsetY'], 6),
            'minYWorld': round(build['minY'], 5),
        },
        'textures': texture_provenance,
        'textureSet': all_texture_provenance,
        'materials': ([{'name': m['name'], 'texture': m['texture'],
                        'alphaMode': m['alphaMode'], 'doubleSided': True}
                       for m in base_materials] +
                      [{'name': m['name'], 'role': 'fade-overlay',
                        'alphaMode': 'BLEND', 'doubleSided': True}
                       for m in fade_materials]),
        'baseMaterials': sorted(base_material_names.values()),
        'fadeMaterials': sorted(fade_material_names.values()),
        'fade': {
            'semantics': ('fade is an OVERLAY on top of the fully opaque base '
                          'primitives (no faces removed; the island body stays '
                          'opaque and cannot show holes). Overlay primitives '
                          'share the base POSITION accessors and duplicate only '
                          'the underside INDICES (triangle centroid y < 0).'),
            'bandFraction': FADE_BAND_FRACTION,
            'bandTopY': round(bottom_y + FADE_BAND_FRACTION * (top_y - bottom_y), 5),
            'minYWorld': round(build['minY'], 5),
            'topY': 0.0,
            'attributes': 'POSITION (shared with base) + TEXCOORD_1 (u=0.5, '
                          'v=clamp((yTop-y)/(yTop-yBottom),0,1))',
            'gradientTexture': ('shared embedded 4x256 RGBA PNG: white RGB, alpha 0 at '
                                'v=0 -> 1 at v=1; the fade starts late (alpha 0 for '
                                'v<0.55, smooth ramp over the last 45%)'),
            'materials': ('emissiveTexture = gradient PNG sampled with the overlay '
                          'TEXCOORD_0 (which carries the same gradient UVs; white RGB x '
                          'emissiveFactor = exactly the app/theme background colour, '
                          'runtime theme overrides emissiveFactor); baseColorTexture = '
                          'same gradient PNG sampled with TEXCOORD_1 so blending alpha = '
                          'gradient alpha; baseColorFactor [0,0,0,1]; alphaMode BLEND; '
                          'doubleSided. Fade materials are emitted only for roles with '
                          'bottom-band faces (no unused materials).'),
        },
        'validation': validation,
        'meshAlphaDecisions': mesh_alpha,
        'nodes': ['Island'],
        'glbBytes': glb_bytes,
        'glbSha256': sha256_file(glb_path),
    }


# ---------------------------------------------------------------------------
# Main.
# ---------------------------------------------------------------------------


def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument('--out-dir', type=Path, default=DEFAULT_OUT)
    parser.add_argument('--manifest', type=Path, default=DEFAULT_MANIFEST)
    parser.add_argument('--scratch-dir', type=Path, default=DEFAULT_SCRATCH)
    args = parser.parse_args(argv)
    args.out_dir.mkdir(parents=True, exist_ok=True)
    scratch = args.scratch_dir
    scratch.mkdir(parents=True, exist_ok=True)

    parser_module = load_parser()
    entries = [build_island(index, stem, parser_module, args.out_dir, scratch)
               for index, stem in ISLANDS.items()]

    total_bytes = sum(entry['glbBytes'] for entry in entries)
    manifest = {
        'schema': 1,
        'warning': ('TEMPORARY DEBUG PLACEHOLDER - not permanent product content. '
                    'Remove together with the debug-only CS island option.'),
        'debugPlaceholder': True,
        'purpose': ('The five actual Cyber Sleuth DigiFarm 3D island field models '
                    '(t3002f..t3006f) as the farm-home island for the debug option, '
                    'replacing the Digimon Links island in parallel.'),
        'runtimeContract': {
            'format': 'self-contained binary glTF 2.0 (.glb, embedded PNG)',
            'upAxis': 'Y-up, right-handed, same world as digifarm/3d/digi_farm_3d.glb',
            'islandNode': 'Island (root, identity TRS; the viewport binds the island bob)',
            'materials': ('emissive-baked / unlit (emissiveTexture, doubleSided, no '
                          'lights). Base: cs_island_NN_tex1_opaque/_tex1_mask/'
                          '_obj1_opaque. Fade overlays: cs_island_NN_tex1_fade/'
                          '_obj1_fade'),
            'targetFootprintWorld': TARGET_FOOTPRINT_WORLD,
            'groundHeightWorld': 0.0,
            'residentHeightWorld': 0.091,
            'textureConvention': ('decoded DDS->PNG textures used as-is; raw engine '
                                  'diffuse UV channel passed through (no pre-flip; '
                                  'sign text upright).'),
        },
        'decisions': {
            'scale': ('Per-island uniform s = 2.4 / max(island size_x, size_z) CS units.'),
            'centering': ('Centered on the COLLISION walkable floor: t300Nc.geom mesh0 '
                          'bounds centre gives x/z; y is shifted by '
                          '-median(collision mesh y) * scale so the floor surface sits '
                          'at world y ~= 0.'),
            'bottomFade': ('Bottom fade is an OVERLAY, not a face split: the base '
                           'primitives keep ALL island faces opaque (no see-through '
                           'holes). Overlay primitives duplicate only the BOTTOM-BAND '
                           'underside INDICES (triangle centroid y < yBandTop, where '
                           'yBandTop = yMin + 0.35*(0-yMin), i.e. the lowest ~35% of '
                           'the island height - keeps the blend draw small) and share '
                           'the base POSITION accessors (no vertex duplication); they '
                           'add TEXCOORD_1 with v=clamp((yTop-y)/(yTop-yBottom)). Overlay '
                           'materials use the shared 4x256 gradient PNG (white RGB, '
                           'alpha 0 at v=0 -> 1 at v=1, fade starting late at '
                           'v>0.55) as both emissiveTexture and baseColorTexture with '
                           'texCoord 1: emissiveFactor ships as the app background '
                           'colour (runtime theme overrides it) and the blending alpha '
                           'is the gradient alpha, so the island bottom fades into the '
                           'app background like the Links rim while the geometry '
                           'underneath stays opaque.'),
            'indexSafety': ('Vertices are deduplicated per primitive. Primitives with '
                            'more than 65,535 vertices are written with UNSIGNED_INT '
                            '(5125) indices - never silently truncated to 16-bit (that '
                            'caused island 05 giant spikes). The builder asserts '
                            'max(index) < POSITION count, the index component type, and '
                            'that no triangle edge exceeds 0.3 world units; per-island '
                            'validation numbers are in islands[].validation.'),
            'lightmap': ('NOT baked (documented diffuse-only fallback): the game '
                         'multiplies the diffuse atlas by t300N_lgt1 sampled with UV2; '
                         'glTF has no second multiply texture and the earlier '
                         'texture-space merge was the broken pipeline.'),
            'alpha': ('Per-primitive alpha from interior-triangle texture-alpha '
                      'sampling: solid terrain/props OPAQUE, additive '
                      'OverlayColorSampler effect meshes MASK/BLEND. doubleSided '
                      'everywhere.'),
        },
        'provenance': {
            'builder': 'tools/digifarm/cs_farm/build_cs_farm.py',
            'command': 'python tools/digifarm/cs_farm/build_cs_farm.py',
            'parsedBy': 'analysis/cs-isle/geom/parse_dscs_model.py',
            'referenceScreenshot': 'analysis/cs-isle/reference/in_game_digifarm_farm1.png',
            'buildIntermediates': 'analysis/cs-isle/cs_farm_build/ (NOT under app assets)',
        },
        'comparison': 'analysis/cs-isle/preview/cs_farm_compare.md',
        'previews': ([f'analysis/cs-isle/preview/cs_island_{index:02d}.png' for index in ISLANDS] +
                     [f'analysis/cs-isle/preview/cs_island_{index:02d}_proxies.png'
                      for index in ISLANDS] +
                     ['analysis/cs-isle/preview/digi_farm_3d_shipped_proxies.png',
                      'analysis/cs-isle/preview/cs_island_01_side.png',
                      'analysis/cs-isle/preview/cs_island_01_below.png',
                      'analysis/cs-isle/preview/cs_island_05_side.png',
                      'analysis/cs-isle/preview/cs_island_05_below.png'] +
                     [f'analysis/cs-isle/preview/cs_island_01_theme_{palette}.png'
                      for palette in ('vb_helper', 'vb_lab', 'vb_arena', 'digimon_net')]),
        'themePreviews': {
            'note': ('Offline only, no per-theme GLBs shipped. v3 recipe (matches '
                     'runtime CsIslandThemeRecolor): per image '
                     'L=0.2126r+0.7152g+0.0722b; lo/hi=percentile(L,2)/percentile(L,98) '
                     '(linear, flat guard -> L\'=0); L\'=clip((L-lo)/(hi-lo),0,1); '
                     't=smoothstep(0,1,L\'); t2=t^2.2; out=mix(base,primary,t2); if '
                     't2>0.85 mix toward accent by (t2-0.85)/0.15; '
                     'out*=(0.9+0.2*L\') clamped; alpha byte-exact. Env mapping '
                     'base=structureDark, primary=energy, accent=secondaryEnergy; '
                     'emissiveFactor 1.0 dark palettes / 0.94 light palettes.'),
        },
        'apkImpact': {
            'glbBytesTotal': total_bytes,
            'glbMiBTotal': round(total_bytes / (1024 * 1024), 3),
            'note': 'Debug-only placeholder; remove with the debug option.',
        },
        'islands': entries,
    }
    manifest_path = args.out_dir / 'manifest.json'
    manifest_path.write_text(json.dumps(manifest, indent=2) + '\n', encoding='utf-8')
    args.manifest.write_text(json.dumps(manifest, indent=2) + '\n', encoding='utf-8')
    print(f'wrote {manifest_path} and {args.manifest} '
          f'(total {total_bytes} B / {total_bytes / (1024 * 1024):.2f} MiB)')


if __name__ == '__main__':
    main()
