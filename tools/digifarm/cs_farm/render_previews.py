"""Render the CS DigiFarm 3D island previews from the farm-home camera.

Run with Blender 5.0:

  blender -b --python tools/digifarm/cs_farm/render_previews.py

Renders in analysis/cs-isle/preview/ (1280x720, 16:9, background
DeepPurpleBgAlt #171327, Filament 50mm lens / 24mm vertical sensor):
  cs_island_01..05.png              app FarmFraming.Home camera
  cs_island_01..05_proxies.png      same camera + resident proxies (h=0.091 world)
  digi_farm_3d_shipped_proxies.png  shipped island baseline + same proxies
  cs_island_01_closeup_props.png    props atlas close-up
  cs_island_01_closeup_ground.png   lawn close-up
  cs_island_01_side.png             side view (culling/fade check)
  cs_island_01_below.png            below view (fade/underside check)
  cs_island_01_theme_<palette>.png  offline recolored theme previews (if generated)
"""

import argparse
import math
import sys
from pathlib import Path

import bpy
from mathutils import Vector

REPO = Path(__file__).resolve().parents[3]

FOCAL_MM = 50.0
SENSOR_MM = 24.0
PITCH = 0.42
TARGET_Y = -0.084
CAM_DISTANCE = 2.94
WIDTH = 1280
HEIGHT = 720
BACKGROUND_SRGB = (0x17 / 255.0, 0x13 / 255.0, 0x27 / 255.0)
RESIDENT_HEIGHT = 0.091
PROXY_RADIUS = 0.018
PROXY_POSITIONS = ((-0.45, -0.28), (0.45, -0.28), (-0.45, 0.28),
                   (0.45, 0.28), (0.0, 0.0))
THEME_SCRATCH = REPO / 'analysis' / 'cs-isle' / 'cs_farm_build' / 'theme'


def srgb_to_linear(value):
    return value / 12.92 if value <= 0.04045 else ((value + 0.055) / 1.055) ** 2.4


def gltf_point_to_blender(point):
    x, y, z = point
    return (x, -z, y)


def reset_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    return bpy.context.scene


def configure_render(scene, output_path):
    scene.render.engine = 'CYCLES'
    scene.cycles.device = 'CPU'
    scene.cycles.samples = 32
    scene.cycles.use_denoising = False
    scene.render.resolution_x = WIDTH
    scene.render.resolution_y = HEIGHT
    scene.render.resolution_percentage = 100
    scene.render.film_transparent = False
    scene.render.image_settings.file_format = 'PNG'
    scene.render.image_settings.color_mode = 'RGB'
    scene.render.image_settings.color_depth = '8'
    scene.view_settings.view_transform = 'Standard'
    scene.view_settings.look = 'None'
    scene.view_settings.exposure = 0.0
    scene.render.filepath = str(output_path)


def configure_world(scene):
    world = bpy.data.worlds.new('FarmHomeBackground')
    world.use_nodes = True
    background = world.node_tree.nodes['Background']
    background.inputs[0].default_value = (
        srgb_to_linear(BACKGROUND_SRGB[0]),
        srgb_to_linear(BACKGROUND_SRGB[1]),
        srgb_to_linear(BACKGROUND_SRGB[2]), 1.0)
    background.inputs[1].default_value = 1.0
    scene.world = world


def configure_camera(scene, eye, target):
    blender_eye = Vector(gltf_point_to_blender(eye))
    blender_target = Vector(gltf_point_to_blender(target))
    camera_data = bpy.data.cameras.new('Camera')
    camera_data.lens = FOCAL_MM
    camera_data.sensor_fit = 'VERTICAL'
    camera_data.sensor_height = SENSOR_MM
    camera_data.clip_start = 0.01
    camera_data.clip_end = 20.0
    camera = bpy.data.objects.new('Camera', camera_data)
    camera.location = blender_eye
    camera.rotation_euler = (blender_target - blender_eye).to_track_quat('-Z', 'Y').to_euler()
    bpy.context.collection.objects.link(camera)
    scene.camera = camera


def add_resident_proxies():
    """5 neutral grey cylinders, app RESIDENT_HEIGHT tall, standing at y=0."""
    material = bpy.data.materials.new('ResidentProxy')
    material.use_nodes = True
    tree = material.node_tree
    tree.nodes.clear()
    output = tree.nodes.new('ShaderNodeOutputMaterial')
    emission = tree.nodes.new('ShaderNodeEmission')
    emission.inputs['Color'].default_value = (0.62, 0.62, 0.66, 1.0)
    emission.inputs['Strength'].default_value = 1.0
    tree.links.new(emission.outputs[0], output.inputs['Surface'])
    for x, z in PROXY_POSITIONS:
        bpy.ops.mesh.primitive_cylinder_add(
            vertices=16, radius=PROXY_RADIUS, depth=RESIDENT_HEIGHT,
            location=(x, -z, RESIDENT_HEIGHT / 2.0))
        proxy = bpy.context.object
        proxy.name = 'ResidentProxy'
        proxy.data.materials.append(material)


def home_eye_target():
    eye = (0.0,
           TARGET_Y + CAM_DISTANCE * math.sin(PITCH),
           CAM_DISTANCE * math.cos(PITCH))
    return eye, (0.0, TARGET_Y, 0.0)


def render_glb(glb_path, output_path, eye, target, proxies=False):
    scene = reset_scene()
    bpy.ops.import_scene.gltf(filepath=str(glb_path))
    if proxies:
        add_resident_proxies()
    configure_world(scene)
    configure_camera(scene, eye, target)
    configure_render(scene, output_path)
    bpy.ops.render.render(write_still=True)
    if not output_path.is_file():
        raise RuntimeError(f'render did not produce {output_path}')
    print(f'rendered {output_path}')


def main(argv):
    parser = argparse.ArgumentParser()
    parser.add_argument('--assets-dir', type=Path,
                        default=REPO / 'app' / 'src' / 'main' / 'assets' / 'digifarm' / 'cs_islands')
    parser.add_argument('--shipped', type=Path,
                        default=REPO / 'app' / 'src' / 'main' / 'assets' / 'digifarm' / '3d' / 'digi_farm_3d.glb')
    parser.add_argument('--out', type=Path,
                        default=REPO / 'analysis' / 'cs-isle' / 'preview')
    args = parser.parse_args(argv)
    args.out.mkdir(parents=True, exist_ok=True)

    eye, target = home_eye_target()
    for index in range(1, 6):
        glb = args.assets_dir / f'cs_island_{index:02d}.glb'
        render_glb(glb, args.out / f'cs_island_{index:02d}.png', eye, target)
        render_glb(glb, args.out / f'cs_island_{index:02d}_proxies.png', eye, target, proxies=True)

    if args.shipped.is_file():
        render_glb(args.shipped, args.out / 'digi_farm_3d_shipped_proxies.png',
                   eye, target, proxies=True)

    island_01 = args.assets_dir / 'cs_island_01.glb'
    # Close-up on the props (palms / signs / fences) around the island centre.
    render_glb(island_01, args.out / 'cs_island_01_closeup_props.png',
               (0.03, 0.48, 0.18), (0.0, 0.08, -0.48))
    # Close-up on the lawn: rails / flowers / paths alignment.
    render_glb(island_01, args.out / 'cs_island_01_closeup_ground.png',
               (0.0, 0.42, 0.62), (0.0, 0.0, 0.0))
    # Side view: fade gradient / no backface-culling holes.
    render_glb(island_01, args.out / 'cs_island_01_side.png',
               (2.35, 0.55, 0.0), (0.0, 0.0, 0.0))
    # From below: underside fade and shell culling check.
    render_glb(island_01, args.out / 'cs_island_01_below.png',
               (0.0, -1.55, 1.25), (0.0, 0.05, 0.0))

    # Island 05 (the one that had the 16-bit index overflow) - explicit side/below
    # renders so the fixed geometry is inspected, not just the home view.
    island_05 = args.assets_dir / 'cs_island_05.glb'
    render_glb(island_05, args.out / 'cs_island_05_side.png',
               (2.35, 0.55, 0.0), (0.0, 0.0, 0.0))
    render_glb(island_05, args.out / 'cs_island_05_below.png',
               (0.0, -1.55, 1.25), (0.0, 0.05, 0.0))

    # Offline theme previews (generated by theme_recolor.py; never shipped).
    if THEME_SCRATCH.is_dir():
        for theme_dir in sorted(THEME_SCRATCH.iterdir()):
            theme_glb = theme_dir / 'cs_island_01.glb'
            if theme_glb.is_file():
                render_glb(theme_glb,
                           args.out / f'cs_island_01_theme_{theme_dir.name}.png', eye, target)


if __name__ == '__main__':
    argv = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    main(argv)
