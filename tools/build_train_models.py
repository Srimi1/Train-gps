"""Build RailTrace's original miniature railway library with Blender 4.5 or later.

Run from the repository root: blender -b -t 4 -P tools/build_train_models.py
"""
from pathlib import Path
import math

import bpy
from mathutils import Vector

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / 'app/src/main/assets/trains'
DESIGN = ROOT / 'design'
CARS = 3
TRACK_PANELS = 22

bpy.ops.object.select_all(action='SELECT')
bpy.ops.object.delete(use_global=False)

def material(name, rgb, roughness=.38, metallic=.0, emission=0):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*rgb, 1)
    mat.use_nodes = True
    node = mat.node_tree.nodes.get('Principled BSDF')
    node.inputs['Base Color'].default_value = (*rgb, 1)
    node.inputs['Roughness'].default_value = roughness
    node.inputs['Metallic'].default_value = metallic
    if emission:
        node.inputs['Emission Color'].default_value = (*rgb, 1)
        node.inputs['Emission Strength'].default_value = emission
    return mat

ink = material('Midnight rubber', (.029, .046, .076), .48)
window = material('Blue glass', (.049, .17, .24), .25, .28)
window_glint = material('Glass edge', (.26, .61, .66), .29)
ivory = material('Warm ivory', (.92, .86, .70))
steel = material('Brushed rail', (.42, .56, .62), .28, .68)
tie = material('Sleeper', (.24, .26, .27), .72)
ballast = material('Ballast', (.18, .23, .24), .92)
grass = material('Slate green', (.074, .142, .129), .89)
platform = material('Platform concrete', (.52, .49, .42), .8)
roof = material('Platform mint', (.035, .29, .24))
safety = material('Platform stripe', (1.0, .64, .17), .47, emission=.08)
lamp = material('Warm lamp', (1.0, .81, .43), .27, emission=2.0)

def empty(name, location, parent=None):
    obj = bpy.data.objects.new(name, None)
    bpy.context.collection.objects.link(obj)
    obj.parent = parent
    obj.location = location
    return obj

def cube(name, dimensions, position, mat, bevel=.04, parent=None):
    bpy.ops.mesh.primitive_cube_add(size=1, location=position)
    obj = bpy.context.object
    obj.name = name
    obj.dimensions = dimensions
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if bevel:
        mod = obj.modifiers.new('Rounded edges', 'BEVEL')
        mod.width = bevel
        mod.segments = 3
        mod = obj.modifiers.new('Weighted normals', 'WEIGHTED_NORMAL')
        mod.keep_sharp = True
    obj.data.materials.append(mat)
    obj.parent = parent
    return obj

def cylinder(name, radius, width, position, mat, parent):
    bpy.ops.mesh.primitive_cylinder_add(vertices=20, radius=radius, depth=width,
                                        location=position, rotation=(math.pi / 2, 0, 0))
    obj = bpy.context.object
    obj.name = name
    obj.parent = parent
    obj.data.materials.append(mat)
    return obj

def car(index, fleet, body, trim):
    group = empty(f'Vehicle{index}', (-2.53 * index, 0, 0))
    lead = index == 0
    express = fleet == 'express'
    tapered = lead and fleet == 'streamlined'
    cube('Chassis', (2.39, .81, .2), (0, 0, .31), ink, .10, group)
    cube('Rounded body', (2.49, .94, .76), (0, 0, .78), body, .19 if tapered else .13, group)
    cube('Roof', (2.34, .87, .19), (-.035, 0, 1.166), ivory, .09, group)
    cube('Roof equipment', (.49, .48, .125), (-.39, 0, 1.315), trim, .058, group)
    if lead and express:
        cube('Pantograph base', (.61, .34, .08), (.37, 0, 1.30), ink, .015, group)
        for side in (-1, 1):
            link = cube('Pantograph arm', (.46, .041, .043), (.32, side * .115, 1.45), steel, .014, group)
            link.rotation_euler.y = side * .49
        cube('Pantograph shoe', (.18, .39, .043), (.38, 0, 1.58), ink, .015, group)
    for side in (-1, 1):
        cube('Belt line', (2.22, .026, .071), (0, side * .472, .64), trim, .018, group)
        for x in (-.83, -.47, -.11, .25, .69):
            wide = .34 if lead and x > .6 else .25
            cube('Carriage window', (wide, .034, .249), (x, side * .475, .924), window, .051, group)
            cube('Window reflection', (wide * .62, .018, .032), (x - .022, side * .497, .991),
                 window_glint, .014, group)
    for i, x in enumerate((-.73, .73)):
        axle = empty(f'Wheel{index}_{i}', (x, 0, .206), group)
        for side in (-1, 1):
            cylinder('Wheel', .184, .13, (0, side * .335, 0), ink, axle)
            cylinder('Wheel hub', .082, .145, (0, side * .351, 0), steel, axle)
            cube('Hub counterweight', (.071, .025, .035), (.087, side * .42, .035), steel, .016, axle)
    if lead:
        cube('Windscreen', (.045, .58, .213), (1.197, 0, .978), window, .069, group)
        cube('Windscreen separator', (.028, .023, .175), (1.224, 0, .978), body, .008, group)
        for side in (-1, 1):
            cube('Circular headlamp', (.07, .134, .124), (1.228, side * .237, .656), lamp, .052, group)
        cube('Pilot', (.21, .70, .15), (1.15, 0, .387), trim, .044, group)
    cube('Coupler', (.22, .19, .124), (-1.239, 0, .35), steel, .028, group)
    return group

def track():
    # Each panel can rotate independently to follow the selected route.
    original = empty('Panel00', (-10.5, 0, 0))
    cube('Ballast bed', (1.055, 1.9, .095), (0, 0, -.046), ballast, .043, original)
    for x in (-.38, 0, .38):
        cube('Sleeper', (.14, 1.22, .105), (x, 0, .040), tie, .018, original)
    for side in (-1, 1):
        cube('Running rail', (1.04, .065, .085), (0, side * .309, .127), steel, .017, original)
    meshes = tuple(original.children)
    for i in range(1, TRACK_PANELS):
        panel = empty(f'Panel{i:02}', (-10.5 + i, 0, 0))
        for mesh in meshes:
            instance = mesh.copy()
            bpy.context.collection.objects.link(instance)
            instance.parent = panel
            instance.location = mesh.location

def station():
    group = empty('Station', (0, 0, 0))
    cube('Platform', (9.85, 1.65, .45), (-1.05, 1.83, .13), platform, .105, group)
    cube('Tactile edge', (9.48, .077, .033), (-1.05, 1.083, .382), safety, .012, group)
    for x in (-5.1, -2.8, -.5, 1.8):
        cube('Canopy post', (.095, .13, 1.48), (x, 2.13, 1.105), ink, .028, group)
    cube('Canopy', (7.72, 1.35, .21), (-1.65, 2.21, 1.88), roof, .091, group)
    for x in (-4.5, -1.8, .75):
        cube('Bench', (.78, .25, .14), (x, 2.27, .65), roof, .035, group)
        for sign in (-1, 1):
            cube('Bench leg', (.05, .12, .31), (x + sign * .25, 2.27, .52), ink, .015, group)
    return group

def look_at(obj, target):
    obj.rotation_euler = (Vector(target) - obj.location).to_track_quat('-Z', 'Y').to_euler()

def add_editing_camera():
    scene = bpy.context.scene
    bpy.ops.object.camera_add(location=(6.3, -8.8, 6.9))
    camera = bpy.context.object
    camera.data.lens = 55
    look_at(camera, (-2.4, 0, .48))
    scene.camera = camera
    bpy.ops.object.light_add(type='AREA', location=(2, -5, 8))
    key = bpy.context.object
    key.data.energy = 1400
    key.data.shape = 'DISK'
    key.data.size = 7
    look_at(key, (-2, 0, .4))
    bpy.ops.object.light_add(type='AREA', location=(-5, 5, 5))
    fill = bpy.context.object
    fill.data.energy = 800
    fill.data.color = (.36, .63, 1.0)
    fill.data.size = 6
    look_at(fill, (-2, 0, .4))

FLEETS = {
    'express': ((.56, .19, .095), (.95, .65, .23)),
    'streamlined': ((.76, .87, .89), (.05, .30, .53)),
    'suburban': ((.10, .48, .40), (.98, .70, .31)),
}
ASSETS.mkdir(parents=True, exist_ok=True)
DESIGN.mkdir(parents=True, exist_ok=True)
bpy.context.preferences.filepaths.save_version = 0
for fleet, (color, stripe) in FLEETS.items():
    bpy.ops.object.select_all(action='SELECT')
    bpy.ops.object.delete(use_global=False)
    body = material(f'{fleet.title()} body', color)
    trim = material(f'{fleet.title()} stripe', stripe)
    for i in range(CARS):
        car(i, fleet, body, trim)
    track()
    station()
    cube('Scenic ground', (33, 19, .30), (-2, 0, -.24), grass, .27)
    bpy.ops.export_scene.gltf(filepath=str(ASSETS / f'{fleet}.glb'), export_format='GLB',
                              export_apply=True, export_yup=True)
    add_editing_camera()
    bpy.ops.wm.save_as_mainfile(filepath=str(DESIGN / f'{fleet}.blend'), compress=True)
