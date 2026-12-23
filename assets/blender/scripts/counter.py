import bpy as b, math
from pathlib import Path
assert b.app.background
base=Path(__file__).resolve().parents[3]
out=base/'Frontend/public'
def part(x,z,w,h,d,color,y=0,rounding=.035):
 b.ops.mesh.primitive_cube_add(location=(x,y,z))
 o=b.context.object
 o.dimensions=(w,d,h)
 b.ops.object.transform_apply(location=False,rotation=False,scale=True)
 q=o.modifiers.new('Radius','BEVEL');q.width=rounding;q.segments=4
 o.data.materials.append(mats[color])
 return o
for name,clip in zip(['saathi-microphone','pos-terminal','receipt-printer','khata-ledger','payment-phone','inventory-shelf','shopping-basket'],['MICROPHONE_ACTIVE','PRODUCT_SELECTION','RECEIPT_PRINT','LEDGER_OPEN','PAYMENT_SUCCESS','INVENTORY_FOCUS','BASKET']):
 b.ops.wm.read_factory_settings(use_empty=True)
 mats=[]
 for i,c in enumerate([(.008,.18,.105),(.018,.025,.03),(.6,.66,.68),(.93,.84,.64),(.05,.96,.59),(.85,.31,.08)]):
  m=b.data.materials.new(str(i));m.use_nodes=True
  n=m.node_tree.nodes.get('Principled BSDF')
  n.inputs['Base Color'].default_value=(*c,1)
  n.inputs['Metallic'].default_value=[.65,.15,.93,0,.1,.2][i]
  mats.append(m)
 s=b.context.scene;s.frame_end=60
 axis='location';delta=.12
 if name.startswith('saathi'):
  def drum(z,r,h,i):
   b.ops.mesh.primitive_cylinder_add(vertices=64,radius=r,depth=h,location=(0,0,z))
   o=b.context.object;o.data.materials.append(mats[i])
   q=o.modifiers.new('Lip','BEVEL');q.width=.018;q.segments=3
   return o
  drum(.08,.54,.16,1);drum(.17,.48,.04,2);drum(.4,.095,.5,2)
  drum(1,.39,.82,0);drum(1.8,.37,.81,1)
  for j in range(19):drum(1.46+j*.04,.38,.016,2)
  for x in [-.42,.42]:part(x,1.08,.055,1,.1,2)
  drum(2.21,.38,.08,0)
  active=drum(1.415,.398,.04,4);axis='scale';delta=.65
  part(0,1,.21,.21,.08,2,-.4,.04)
  part(0,1,.04,.12,.02,1,-.45)
 elif name.startswith('pos'):
  part(0,.06,1,.12,.65,1);part(0,.4,.2,.7,.2,2)
  part(0,1,1.8,1.14,.16,1)
  active=part(0,1,1.66,1,.03,0,-.09)
  for j in range(4):part(-.2,1.3-j*.17,1-j*.1,.04,.02,3,-.12)
  delta=.025
 elif name.startswith('receipt'):
  part(0,.45,1.4,.9,1.1,1,0,.12);part(0,.9,1.12,.04,.16,2)
  part(.47,.7,.1,.04,.02,4,-.55)
  active=part(0,.56,.94,.78,.025,3);delta=.69
 elif name.startswith('khata'):
  part(0,.05,1.4,.1,1.9,0);part(0,.16,1.35,.16,1.84,3)
  active=part(0,.29,1.4,.08,1.9,0)
  for v in active.data.vertices:v.co.x+=.7
  active.location.x=-.7;axis='rotation_euler';delta=-2.95
 elif name.startswith('payment'):
  part(0,1,1,2,.13,2,0,.064);part(0,1,.96,1.96,.04,1,-.07)
  active=part(0,1,.89,1.84,.02,0,-.1)
  for x,z,a,w in [(-.12,1,-.75,.23),(.08,1.06,.76,.4)]:
   part(x,z,w,.065,.025,4,-.125).rotation_euler.y=a
  axis='scale';delta=.045
 elif name.startswith('inventory'):
  for x in [-1,1]:part(x,.95,.08,1.9,.6,0)
  for j in range(4):
   part(0,.04+j*.47,2,.08,.6,3)
   for k in range(6):active=part((k-2.5)*.31,.26+j*.47,.28,.36,.4,[0,5,3][(k+j)%3])
  delta=.09
 else:
  part(0,.08,1.8,.16,1,0)
  for y in [-.47,.47]:
   part(0,.8,1.8,.12,.08,0,y)
   for k in range(13):part((k-6)*.14,.43,.07,.75,.06,0,y)
  for x in [-.86,.86]:active=part(x,.44,.08,.8,.94,0)
  delta=.02
 idx=1 if axis=='rotation_euler' else 2
 v=getattr(active,axis);start=v[idx]
 for f,factor in [(1,0),(38,1),(60,1 if clip in ['LEDGER_OPEN','RECEIPT_PRINT'] else 0)]:
  v[idx]=start+delta*factor;active.keyframe_insert(data_path=axis,frame=f)
 active.animation_data.action.name=clip
 s.frame_set(1)
 b.ops.wm.save_as_mainfile(filepath=str(base/'assets/blender/source'/(name+'.blend')))
 b.ops.export_scene.gltf(filepath=str(out/(name+'.glb')),export_apply=True,export_animation_mode='ACTIONS')
