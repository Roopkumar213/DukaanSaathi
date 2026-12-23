"""Run with portable Blender --background --factory-startup --python metrics.py."""
import bpy
from pathlib import Path
from mathutils import Vector

root = Path(__file__).resolve().parents[3]
output = root / "Frontend/public/metrics"
output.mkdir(exist_ok=True)

for model, frame, elevation in [
    ("pos-terminal", 1, 4),
    ("receipt-printer", 38, 5),
    ("khata-ledger", 1, 10),
    ("inventory-shelf", 1, 4),
]:
    bpy.ops.wm.open_mainfile(filepath=str(root / "assets/blender/source" / (model + ".blend")))
    scene = bpy.context.scene
    scene.frame_set(frame)
    objects = list(scene.objects)
    if model == "inventory-shelf":
        for o in objects:
            if o.dimensions.x < .4 and o.dimensions.z < .5 and o.location.x > -.4:
                o.hide_render = True

    def stripe(x, y, z, w, d, h, material):
        bpy.ops.mesh.primitive_cube_add(location=(x,y,z))
        o = bpy.context.object
        o.dimensions = (w,d,h)
        o.data.materials.append(material)

    if model == "khata-ledger":
        stripe(-.55,0,.335,.07,1.85,.02,bpy.data.materials["3"])
        stripe(.07,-.19,.335,.77,.45,.02,bpy.data.materials["3"])
        for i in range(2):
            stripe(.07,-.12-i*.14,.35,.49,.04,.01,bpy.data.materials["0"])
    if model == "receipt-printer":
        for i in range(4):
            stripe(0,-.017,1.52-i*.13,.65 if i<3 else .4,.02,.045,bpy.data.materials["1"])

    points = [o.matrix_world @ Vector(v) for o in objects for v in o.bound_box]
    target = Vector([(min(axis)+max(axis))/2 for axis in zip(*points)])
    def aim(o):
        o.rotation_euler = (target-o.location).to_track_quat('-Z','Y').to_euler()
    bpy.ops.object.camera_add(location=target+Vector((5,-9,elevation)))
    camera = scene.camera = bpy.context.object
    aim(camera)
    camera.data.type = 'ORTHO'
    bpy.context.view_layer.update()
    camera.data.ortho_scale = 2.12*max(abs(c) for p in points for c in (camera.matrix_world.inverted() @ p)[:2])
    for pos, power in [((-3,-4,6),680),((4,-2,3),310),((0,4,5),550)]:
        bpy.ops.object.light_add(type='AREA',location=pos)
        light = bpy.context.object
        light.data.energy = power
        light.data.size = 4
        aim(light)
    scene.render.engine = 'CYCLES'
    scene.cycles.samples = 8
    scene.cycles.use_denoising = True
    scene.render.film_transparent = True
    scene.render.resolution_x = scene.render.resolution_y = 192
    scene.render.image_settings.file_format = 'WEBP'
    scene.render.image_settings.color_mode = 'RGBA'
    scene.render.image_settings.quality = 94
    scene.render.filepath = str(output / (model+'.webp'))
    bpy.ops.render.render(write_still=True)
