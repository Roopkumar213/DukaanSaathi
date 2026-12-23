"""Run in a fresh Blender scene. ROOT is the repository directory."""
import bpy as b, math, os
from mathutils import Vector
root=globals().get('ROOT',os.getcwd())
out=os.path.join(root,'Frontend','public','navigation')
os.makedirs(out,exist_ok=True)
s=b.context.scene
b.ops.object.select_all(action='SELECT')
b.ops.object.delete()
s.render.engine='CYCLES'
s.cycles.samples=8
s.cycles.use_denoising=True
s.render.film_transparent=True
s.render.image_settings.file_format='PNG'
s.render.image_settings.color_mode='RGBA'
s.render.resolution_percentage=100
s.view_settings.view_transform='AgX'
s.view_settings.look='AgX - Medium High Contrast'
s.world.color=(.48,.53,.6)
s.world.use_nodes=True
s.world.node_tree.nodes.get('Background').inputs[0].default_value=(.52,.61,.7,1)
def mat(name,color):
 m=b.data.materials.new(name)
 m.use_nodes=True
 p=m.node_tree.nodes.get('Principled BSDF')
 p.inputs['Base Color'].default_value=(*color,1)
 p.inputs['Roughness'].default_value=.27
 p.inputs['Metallic'].default_value=.12
 return m
T,D,M,G,W,R=[mat(n,c) for n,c in [('Jade',(.002,.31,.24)),('Deep sea',(.008,.042,.066)),('Seafoam',(.07,.82,.56)),('Mango',(1,.38,.012)),('Porcelain',(1,.95,.78)),('Coral',(.94,.072,.034))]]
def finish(m):
 o=b.context.object
 o.data.materials.append(m)
 for f in o.data.polygons:f.use_smooth=True
 return o
def box(x,z,w,h,m,y=0,d=.52,r=.1,a=0):
 b.ops.mesh.primitive_cube_add(size=1,location=(X+x,y,z))
 o=finish(m)
 o.dimensions=(w,d,h)
 b.ops.object.transform_apply(location=False,rotation=False,scale=True)
 mod=o.modifiers.new('Soft edges','BEVEL')
 mod.width=min(r,min(w,h,d)*.49)
 mod.segments=6
 o.modifiers.new('Normals','WEIGHTED_NORMAL')
 o.rotation_euler.y=a
 return o
def disk(x,z,r,m,y=-.3,d=.16):
 b.ops.mesh.primitive_cylinder_add(vertices=64,radius=r,depth=d,location=(X+x,y,z),rotation=(math.pi/2,0,0))
 o=finish(m)
 mod=o.modifiers.new('Round rim','BEVEL')
 mod.width=min(.055,d*.35)
 mod.segments=4
 o.modifiers.new('Normals','WEIGHTED_NORMAL')
def wave(z,y,m):
 for i,h in enumerate([.27,.56,.85,.56,.27]):box((i-2)*.27,z,.17,h,m,y,.15,.08)
names=['logo','overview','sales','inventory','khata','payments','ai-assistant','activity','reports','settings']
for j,name in enumerate(names):
 X=j*6
 if j==0:
  box(0,-.12,2.14,1.98,T,0,.82,.36)
  box(-.49,-.99,.54,.54,T,0,.52,.085,.785)
  box(0,.92,2.14,.34,D,0,.6,.16)
  for i in range(5):
   x=(i-2)*.49
   m=G if i%2==0 else W
   o=box(x,.76,.495,.74,m,-.33,.33,.09)
   o.rotation_euler.x=.86
   disk(x,.51,.247,m,-.59,.35)
  wave(-.39,-.445,W)
 elif j==1:
  for i,m in enumerate([T,G,M,T]):box((i%2-.5)*1.09,(.5-i//2)*1.09,.98,.98,m,0,.66,.22)
 elif j==2:
  box(0,.04,1.98,1.16,T,0,1,.19)
  box(0,.58,2.16,.23,M,0,1.09,.1)
  box(-1,.79,.72,.19,G,0,.27,.09,.95)
  for x in [-.61,.61]:
   disk(x,-.76,.31,D,-.25,.37)
   disk(x,-.76,.14,W,-.46)
  for x in [-.48,0,.48]:box(x,.01,.16,.6,W,-.51,.12)
 elif j==3:
  box(0,-.1,1.94,1.66,G,0,1.51,.16)
  box(0,.57,2.08,.4,G,0,1.61)
  box(0,.79,.46,.06,T,0,1.62)
  box(0,.36,.46,.83,T,-.812,.09)
  box(-.42,-.45,.65,.29,W,-.76,.07)
 elif j==4:
  box(0,0,1.73,2.19,T,0,.68,.17)
  box(.11,0,1.62,1.98,W,0,.47)
  box(.03,0,1.73,2.18,T,-.32,.21)
  box(-.62,0,.24,2.17,D,-.39,.19)
  box(.53,-.05,.19,2.26,G,-.425,.12)
  for z,w in [(.47,.77),(.13,.53)]:box(-.09,z,w,.14,W,-.45,.1)
 elif j==5:
  box(-.12,.38,1.87,1.18,G,.2,.23,.1,-.25)
  box(0,-.2,2.16,1.55,T,0,.66,.21)
  box(.73,-.21,.87,.65,D,-.36,.29,.14)
  disk(.56,-.21,.14,G,-.535)
 elif j==6:
  box(0,.1,2.24,1.8,T,0,.88,.43)
  box(-.56,-.73,.59,.59,T,0,.5,.09,.785)
  wave(.08,-.47,W)
  disk(.88,.87,.31,G,-.42,.33)
 elif j==7:
  disk(0,0,1.14,T,0,.58)
  disk(0,0,.91,W,-.3)
  box(0,.32,.16,.78,D,-.44,.15)
  box(.23,-.13,.66,.16,D,-.44,.15,.07,.53)
  disk(0,0,.17,R,-.54)
 elif j==8:
  for i,m in enumerate([M,T,G]):
   h=.75+i*.62
   box((i-1)*.75,h/2-.94,.63,h,m,0,.76,.14)
  box(0,-1,2.39,.2,D,0,.9)
 else:
  for i in range(8):
   a=i*math.pi/4
   box(.94*math.sin(a),.94*math.cos(a),.48,.58,T,0,.55,.11,a)
  disk(0,0,.96,T,0,.61)
  disk(0,0,.63,D,-.32)
  disk(0,0,.43,G,-.45,.23)
b.ops.object.camera_add()
cam=b.context.object
s.camera=cam
cam.data.type='ORTHO'
for i,name in enumerate(names):
 X=i*6
 cam.data.ortho_scale=3.05 if i==0 else 2.9
 cam.location=(X+ (2 if i==0 else 4),-12,5 if i==3 else 2.9)
 cam.rotation_euler=(Vector((X,0,0))-cam.location).to_track_quat('-Z','Y').to_euler()
 if i==0:
  for pos,power,size in [((-4,-5,7),850,5),((3,2,5),1050,4),((4,-4,1),220,4)]:
   b.ops.object.light_add(type='AREA',location=pos)
   l=b.context.object
   l.data.energy=power
   l.data.shape='DISK'
   l.data.size=size
   l.rotation_euler=(-Vector(pos)).to_track_quat('-Z','Y').to_euler()
   l.parent=cam
   l.matrix_parent_inverse=cam.matrix_world.inverted()
  b.ops.wm.save_as_mainfile(filepath=os.path.join(root,'assets','blender','source','navigation.blend'),compress=True)
 s.render.resolution_x=s.render.resolution_y=512 if i==0 else 192
 if name=='logo':continue  # The approved mark has its own talking-shop.blend scene.
 s.render.filepath=os.path.join(out,name+'.png')
 b.ops.render.render(write_still=True)
