import bpy as b, math, random
from pathlib import Path
from mathutils import Vector
assert b.app.background
b.ops.wm.read_factory_settings(use_empty=True)
root=Path(__file__).resolve().parents[3]
out=root/'Frontend/public'
src=root/'assets/blender/source'
src.mkdir(exist_ok=True)
s=b.context.scene
random.seed(17)
def paint(name,c,metal=0):
 m=b.data.materials.new(name)
 m.use_nodes=True
 n=m.node_tree.nodes.get('Principled BSDF')
 n.inputs['Base Color'].default_value=(*c,1)
 n.inputs['Metallic'].default_value=metal
 return m
oak=paint('Honey oak',(.58,.29,.11))
green=paint('Forest',(.012,.16,.105))
cream=paint('Plaster',(.93,.79,.54))
ink=paint('Iron',(.025,.035,.04),.45)
silver=paint('Steel',(.51,.56,.6),.72)
colors=[paint(str(i),c) for i,c in enumerate([(.85,.15,.04),(.99,.56,.025),(.11,.38,.52),(.52,.05,.09)])]+[green,cream]
def box(x,y,z,w,d,h,m,r=.018):
 b.ops.mesh.primitive_cube_add(location=(x,y,z))
 o=b.context.object
 o.dimensions=w,d,h
 b.ops.object.transform_apply(location=False,rotation=False,scale=True)
 o.data.materials.append(m)
 if r:
  q=o.modifiers.new('Edge','BEVEL')
  q.width=r;q.segments=2
 return o
def sign(x,y,z,t,size,m):
 b.ops.object.text_add(location=(x,y,z),rotation=(math.pi/2,0,0))
 o=b.context.object;o.data.body=t;o.data.align_x='CENTER';o.data.align_y='CENTER';o.data.size=size;o.data.extrude=.005;o.data.materials.append(m)
box(0,0,0,6,3.8,.23,oak,.08)
box(0,0,.15,5.9,3.7,.1,cream)
box(0,1.64,1.8,5.8,.18,3.4,cream)
for x in [-2.8,2.8]:
 box(x,.45,1.8,.18,2.45,3.3,cream)
 box(x,-.88,1.8,.22,.22,3.3,green)
 box(x,-1.02,1.8,.07,.05,3.3,silver)
box(0,.3,3.54,6,3,.2,oak)
box(0,-1.17,3.6,5.95,.22,.69,green)
sign(0,-1.3,3.61,'DukaanSaathi',.55,cream)
for i in range(23):
 o=box((i-11)*.254,-1.48,3.17,.255,.64,.075,cream if i%2 else green)
 o.rotation_euler.x=.25
 box((i-11)*.254,-1.78,3.03,.255,.06,.16,cream if i%2 else green)
for x in [-1.72,0,1.72]:
 box(x,1.43,1.62,1.7,.12,2.85,oak)
 for j in range(6):
  z=.3+j*.46
  box(x,1.13,z,1.69,.55,.07,oak)
  for k in range(7):
   a=x+(k-3)*.224
   h=random.uniform(.29,.39)
   box(a,1.08,z+h/2+.04,.207,.31,h,colors[(j+int(x*3)+k//3)%6])
   box(a,.92,z+.21,.16,.012,.085,cream,0)
   box(a,.91,z+.21,.09,.01,.018,green,0)
box(-.6,-.68,.67,3.62,.83,.95,green)
for i in range(44):box(-2.33+i*.08,-1.11,.68,.047,.04,.83,oak,.006)
box(-.6,-.68,1.18,3.82,.98,.12,cream)
box(-.7,-.69,1.36,.16,.13,.32,ink)
box(-.7,-.7,1.61,.83,.1,.5,ink)
box(-.7,-.76,1.61,.75,.02,.42,green)
sign(-.7,-.78,1.6,'Rs. 90',.15,cream)
box(.27,-.65,1.4,.46,.4,.3,ink)
box(.27,-.85,1.45,.32,.02,.035,silver)
for i in range(3):
 x=1.51+i*.47
 box(x,-1.29,.43,.45,.6,.45,oak)
 for k in range(12):
  b.ops.mesh.primitive_ico_sphere_add(subdivisions=2,radius=.085,location=(x+(k%3-1)*.13,-1.51+k//3*.14,.67+random.random()*.05))
  b.context.object.data.materials.append(colors[i if i<2 else 4])
for o in list(s.objects):
 if o.type=='FONT':
  b.context.view_layer.objects.active=o
  b.ops.object.convert(target='MESH')
b.ops.export_scene.gltf(filepath=str(out/'dukaansaathi-store.glb'),export_apply=True)
def aim(o):o.rotation_euler=(Vector((0,0,1.77))-o.location).to_track_quat('-Z','Y').to_euler()
b.ops.object.camera_add(location=(5,-12,5.8))
s.camera=b.context.object;aim(s.camera);s.camera.data.type='ORTHO';s.camera.data.ortho_scale=7.9
for pos,e in [((-4,-5,7),950),((5,-3,6),650),((0,0,3.28),65)]:
 b.ops.object.light_add(type='AREA',location=pos)
 l=b.context.object;l.data.energy=e;l.data.size=4;aim(l)
s.render.engine='CYCLES';s.cycles.samples=5;s.cycles.use_denoising=True
s.render.film_transparent=True;s.render.resolution_x=1080;s.render.resolution_y=810
s.render.image_settings.file_format='WEBP';s.render.image_settings.color_mode='RGBA';s.render.filepath=str(out/'studio.webp')
b.ops.wm.save_as_mainfile(filepath=str(src/'shop.blend'))
b.ops.render.render(write_still=True)
