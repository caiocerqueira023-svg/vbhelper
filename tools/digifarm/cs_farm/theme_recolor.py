"""Offline theme previews: recolor island 01's textures per environment palette.

Run with the bundled Python:

  python tools/digifarm/cs_farm/theme_recolor.py

Writes temporary (NOT shipped) GLBs to analysis/cs-isle/cs_farm_build/theme/
<palette>/cs_island_01.glb, then render_previews.py renders them.  The recipe
matches the runtime implementation (CsIslandThemeRecolor.recolorIslandPixels,
v5, per image, per pixel, sRGB 0..1):

  Owner round 4 final: "keep the original texture detail, shift its hue to the
  theme" + "I miss some actual colours and actual white".  So only the island's
  DOMINANT hue family (grass/turf) moves onto the theme hue; the authored
  decorations (flowers, fences, paths, water) and the actual white/grey stone
  keep their colours.
  1) RGB -> HSV (h = 0..1, s = 0..1, v = 0..1).
  2) Per IMAGE dominant hue: circular mean of pixel hues, weighted by s*v for
     pixels with alpha > 16 and s > 0.15; 0 when nothing qualifies.
  3) Hue band weight: full theme shift within 0.08 turn (~29 deg) of the
     dominant hue, fading to no shift at 0.22 turn (~79 deg):
       w = clamp((0.22 - |shortestDelta(hue, dominant)|) / (0.22 - 0.08), 0, 1)
  4) shiftedHue = themeHue + shortestDelta(hue, dominant) * 0.25
     (deviations compressed to 0.25 inside the band);
     newHue = mix(hue, shiftedHue, w) - outside the band the authored hue wins.
  5) S' = clamp(s * 0.97), V' = clamp(v * 0.97): the texture keeps its own
     shading/pattern contrast; whites/greys stay white/grey (their hue band
     weight is irrelevant at s≈0).
  6) HSV -> RGB, alpha copied through byte-for-byte.

Env-palette mapping: themeHue = energy colour.  emissiveFactor 1.0 for dark
palettes, 0.94 for light.
"""

import io
import json
import math
import struct
from pathlib import Path

import numpy as np
from PIL import Image

REPO = Path(__file__).resolve().parents[3]
ASSET = REPO / 'app' / 'src' / 'main' / 'assets' / 'digifarm' / 'cs_islands' / 'cs_island_01.glb'
THEME_MANIFEST = REPO / 'app' / 'src' / 'main' / 'assets' / 'environment_themes' / 'manifest.json'
OUT_ROOT = REPO / 'analysis' / 'cs-isle' / 'cs_farm_build' / 'theme'


def hex_rgb(value):
    value = value.lstrip('#')
    return np.array([int(value[i:i + 2], 16) / 255.0 for i in (0, 2, 4)], dtype=np.float64)


def rgb_hue(rgb):
    """Hue (0..1) of one sRGB colour, matching colorsys' convention."""
    r, g, b = float(rgb[0]), float(rgb[1]), float(rgb[2])
    mx, mn = max(r, g, b), min(r, g, b)
    delta = mx - mn
    if delta <= 1e-6:
        return 0.0
    if mx == r:
        hue = ((g - b) / delta) % 6.0
    elif mx == g:
        hue = (b - r) / delta + 2.0
    else:
        hue = (r - g) / delta + 4.0
    return (hue / 6.0) % 1.0


# Full theme shift within this hue distance (turns), fading out to no shift.
HUE_BAND_FULL = 0.08
HUE_BAND_END = 0.22


def recolor(rgba, primary):
    """Runtime-equivalent v5 recolor: dominant-hue band shift, decorations kept."""
    rgb = rgba[:, :, :3].astype(np.float64) / 255.0
    alpha = rgba[:, :, 3]
    r, g, b = rgb[:, :, 0], rgb[:, :, 1], rgb[:, :, 2]
    mx = rgb.max(axis=2)
    mn = rgb.min(axis=2)
    delta = mx - mn
    v = mx
    s = np.where(mx > 1e-6, delta / np.maximum(mx, 1e-6), 0.0)
    hue = np.zeros_like(mx)
    nonzero = delta > 1e-6
    rmax = nonzero & (mx == r)
    gmax = nonzero & (mx == g) & ~rmax
    bmax = nonzero & ~rmax & ~gmax
    hue[rmax] = ((g[rmax] - b[rmax]) / delta[rmax]) % 6.0
    hue[gmax] = ((b[gmax] - r[gmax]) / delta[gmax]) + 2.0
    hue[bmax] = ((r[bmax] - g[bmax]) / delta[bmax]) + 4.0
    hue = (hue / 6.0) % 1.0

    # Per-image dominant hue: circular mean weighted by s*v on coloured pixels.
    weights = np.where((alpha > 16) & (s > 0.15), s * v, 0.0)
    if float(weights.sum()) > 1e-6:
        angles = hue * 2.0 * math.pi
        dominant = math.atan2(float((np.sin(angles) * weights).sum()),
                              float((np.cos(angles) * weights).sum())) / (2.0 * math.pi)
        dominant %= 1.0
    else:
        dominant = 0.0

    theme_hue = rgb_hue(primary)
    shift = (hue - dominant + 0.5) % 1.0 - 0.5
    shifted_hue = (theme_hue + shift * 0.25) % 1.0
    band = np.clip((HUE_BAND_END - np.abs(shift)) / (HUE_BAND_END - HUE_BAND_FULL), 0.0, 1.0)
    new_hue = (hue + (shifted_hue - hue) * band) % 1.0
    new_s = np.clip(s * 0.97, 0.0, 1.0)
    new_v = np.clip(v * 0.97, 0.0, 1.0)

    # HSV -> RGB (vectorized; h in 0..1).
    h6 = (new_hue * 6.0) % 6.0
    sector = np.floor(h6).astype(np.int32)
    f = h6 - sector
    p = new_v * (1.0 - new_s)
    q = new_v * (1.0 - new_s * f)
    t = new_v * (1.0 - new_s * (1.0 - f))
    out = np.zeros_like(rgb)
    for index, (rr, gg, bb) in enumerate(((new_v, t, p), (q, new_v, p), (p, new_v, t),
                                         (p, q, new_v), (t, p, new_v), (new_v, p, q))):
        mask = sector == index
        out[mask, 0] = rr[mask]
        out[mask, 1] = gg[mask]
        out[mask, 2] = bb[mask]
    out = np.clip(out, 0.0, 1.0)
    return np.dstack([np.clip(out * 255.0 + 0.5, 0, 255).astype(np.uint8), alpha])


def read_glb(path):
    raw = path.read_bytes()
    magic, version, length = struct.unpack_from('<III', raw, 0)
    assert magic == 0x46546C67 and version == 2 and length == len(raw)
    offset = 12
    doc = None
    payload = b''
    while offset + 8 <= len(raw):
        chunk_length, chunk_type = struct.unpack_from('<II', raw, offset)
        offset += 8
        chunk = raw[offset:offset + chunk_length]
        offset += chunk_length
        if chunk_type == 0x4E4F534A:
            doc = json.loads(chunk.decode('utf-8'))
        elif chunk_type == 0x004E4942:
            payload = chunk
    return doc, payload


def write_glb(path, doc, payload):
    encoded = json.dumps(doc, separators=(',', ':')).encode('utf-8')
    encoded += b' ' * (-len(encoded) % 4)
    payload = payload + b'\x00' * (-len(payload) % 4)
    out = bytearray(b'glTF')
    out += struct.pack('<I', 2)
    out += struct.pack('<I', 12 + 8 + len(encoded) + 8 + len(payload))
    out += struct.pack('<I', len(encoded)) + b'JSON' + encoded
    out += struct.pack('<I', len(payload)) + b'BIN\x00' + payload
    path.write_bytes(out)


def recolor_glb(source, target, palette):
    doc, payload = read_glb(source)
    views = doc['bufferViews']
    replacements = {}
    for image in doc.get('images', []):
        if image.get('name') == 'cs_island_fade_gradient':
            # Runtime parity: the runtime never recolors the fade gradient image.
            print('  image cs_island_fade_gradient kept as-is')
            continue
        view_index = image['bufferView']
        view = views[view_index]
        start = view.get('byteOffset', 0)
        blob = payload[start:start + view['byteLength']]
        array = np.array(Image.open(io.BytesIO(blob)).convert('RGBA'))
        recolored = recolor(array, palette['primary'])
        buffer = io.BytesIO()
        Image.fromarray(recolored, mode='RGBA').save(buffer, format='PNG', compress_level=9)
        replacements[view_index] = buffer.getvalue()
        print(f'  image {image.get("name")} recolored (hue shift, detail preserved)')
    new_payload = bytearray()
    for view_index, view in enumerate(views):
        while len(new_payload) % 4:
            new_payload.append(0)
        start = view.get('byteOffset', 0)
        blob = replacements.get(view_index, payload[start:start + view['byteLength']])
        view['byteOffset'] = len(new_payload)
        view['byteLength'] = len(blob)
        new_payload.extend(blob)
    while len(new_payload) % 4:
        new_payload.append(0)
    doc['buffers'] = [{'byteLength': len(new_payload)}]
    for material in doc.get('materials', []):
        material['emissiveFactor'] = [palette['emissiveFactor']] * 3
    target.parent.mkdir(parents=True, exist_ok=True)
    write_glb(target, doc, bytes(new_payload))
    print(f'wrote {target} ({target.stat().st_size} B)')


def main():
    manifest = json.loads(THEME_MANIFEST.read_text(encoding='utf-8'))
    for name, palette in manifest['palettes'].items():
        entry = {
            'primary': hex_rgb(palette['energy']),
            'emissiveFactor': 0.94 if palette.get('light') else 1.0,
        }
        target = OUT_ROOT / name / 'cs_island_01.glb'
        print(f'palette {name} (light={palette.get("light")}, '
              f'emissiveFactor={entry["emissiveFactor"]})')
        recolor_glb(ASSET, target, entry)


if __name__ == '__main__':
    main()
