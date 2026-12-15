"""Build voxel meshes against the two authored material sheets. Run from the project root."""
import json
from pathlib import Path
from math import sin, cos, pi

root = Path("src/main/resources/assets/bruzeconomy")
blocks = []
materials = dict(zip("ink gold iron light copper ember ribbon walnut face dial crest glass ticker".split(),range(13)))
slabs = dict(wood=(0,0), brushed=(8,0), steel=(0,8), velvet=(8,8))
sides = "north west south east up down".split()


def face(name):
    if name in slabs:
        u,v = slabs[name]
        return dict(texture="#inlay",uv=[u,v,u+8,v+8])
    i = materials[name]
    u,v = i%4*4,i//4*4
    return dict(texture="#details",uv=[u,v,u+4,v+4])


def block(x,y,z,w,h,d,mat,front=None,rot=None,only=sides):
    b = {"from":[x,y,z],"to":[round(x+w,3),round(y+h,3),round(z+d,3)],
         "faces":{s:face(front if s=="north" and front else mat) for s in only}}
    if rot:
        axis,angle,origin = rot
        b["rotation"] = dict(axis=axis,angle=angle,origin=origin)
    if mat in ("light","ember"):
        b["shade"] = False
        for f in b["faces"].values():
            f["neoforge_data"] = {"block_light":14,"sky_light":12}
    blocks.append(b)


def write(name):
    model = dict(parent="minecraft:block/block",render_type="minecraft:cutout",
                 ambientocclusion=False,textures=dict(particle="bruzeconomy:block/inlay",
                 details="bruzeconomy:block/details",inlay="bruzeconomy:block/inlay"),elements=blocks,
                 display=dict(gui=dict(rotation=[26,218,0],translation=[0,-.5,0],scale=[.65]*3)))
    (root/f"models/block/{name}.json").write_text(json.dumps(model,separators=(',',':')).replace('},{"from"', '},\n{"from"')+'\n')
    variants = {"facing="+f:dict(model="bruzeconomy:block/"+name,y=i*90)
                for i,f in enumerate(("north","east","south","west"))}
    (root/f"blockstates/{name}.json").write_text(json.dumps(dict(variants=variants),indent=2)+'\n')
    print(name,len(blocks))
    blocks.clear()


def coin(x,y,z,n):
    for j in range(n):
        for a in (0,45):
            block(x-1.1,y+j*.55,z-1.1,2.2,.52,2.2,"gold",rot=("y",a,[x,y,z]) if a else None,
                  only=sides if not a else sides[:4])


# The counting house. Two storeys with a bevelled glass canopy and a mechanical till.
block(.65,.4,.65,14.7,9.4,14.7,"wood")
block(.4,0,.4,15.2,1,15.2,"walnut")
block(.3,8.7,.3,15.4,1.4,15.4,"copper")
block(.15,9.75,.15,15.7,.55,15.7,"gold")
block(1,10.3,1,14,.35,14,"steel")
for x in (0,14):
    for z in (0,14):
        block(x+.25,.5,z+.25,1.5,9,1.5,"walnut")
        for y in (0,8.6):
            block(x,y,z,2,1.4,2,"iron")
            block(x+.55,y+.35,z-.12,.9,.75,2.24,"gold")
        block(x+.4,10,z+.4,1.2,6,1.2,"iron")
        for y in (10,15.5):
            block(x+.18,y,z+.18,1.64,1.1,1.64,"gold")
        block(x+.5,5,z+.15,1,3,1.7,"light")
        for y in (4.75,7.8):
            block(x+.25,y,z,1.5,.5,2,"copper")
# Side flywheels and front dial.
for x in (.18,15.14):
    block(x,2.5,4.5,.68,6,6,"dial")
    block(x-.18,4.5,6.5,1,2,2,"brushed")
block(2.1,1.3,.4,11.8,2.45,.55,"gold")
block(2.4,1.6,.23,11.2,1.85,.35,"walnut")
block(5.9,.75,.06,4.2,3.25,.33,"ribbon","crest")
block(2.35,5.25,.18,5,2.7,.6,"gold")
block(2.78,6.1,.02,4.15,.9,.26,"ink")
block(2.2,4.5,-.8,5.2,.65,1.7,"brushed")
block(2.5,5,-.5,4.6,.23,1.3,"steel")
block(8.25,3.95,.15,5.3,5.3,.65,"copper","dial")
for i in range(8):
    a=i*pi/4
    block(round(10.45+2.72*cos(a),2),round(6.15+2.72*sin(a),2),.02,.85,.85,.48,"gold")
block(10.36,6.1,-.24,1,1,.55,"gold")
# Glass walls, folded eaves, interior lamp and coin dais.
block(1,10.5,1,14,5.5,14,"glass",only=sides[:4])
for x in (.5,14.4):
    for z,angle in ((1,45),(15,-45)):
        block(x,16,z-.5,1.1,4.3,1,"iron",rot=("x",angle,[x,16,z]))
    block(x,18.6,4,1.1,1.1,8,"gold")
for z,angle in ((1,45),(15,-45)):
    block(1,16,z-.05,14,4.22,.1,"glass",rot=("x",angle,[8,16,z]),only=["north","south"])
block(.75,19,3.7,14.5,.65,8.6,"copper")
block(1.2,19.62,4,13.6,.38,8,"brushed")
block(3,18.6,3.1,10,2.4,1.5,"wood")
block(3,18.45,2.98,10,.45,1.7,"gold")
block(6,18,2.8,4,4,1,"ribbon","crest")
for x in (4,11):block(x,19.25,2.85,1,1,1,"gold",rot=("z",45,[x+.5,19.75,3]))
block(7.5,17.7,7.5,1,1.5,1,"ink")
block(6.9,15.8,6.9,2.2,2.1,2.2,"light")
for y in (15.6,17.7):block(6.7,y,6.7,2.6,.4,2.6,"gold")
for a in (0,45):
    block(4,10.65,4,8,.6,8,"copper",rot=("y",a,[8,11,8]) if a else None,only=sides if not a else sides[:4])
coin(5.25,11.25,6.75,3)
coin(8,11.25,8.6,6)
coin(10.75,11.25,6.75,2)
write("vendor")

# The broker. A brass-banded, clipped-corner bath, a floating face and a silk stovepipe hat.
def octagon(y,h,w,mat):
    for a in (0,45):
        block(8-w/2,y,8-w/2,w,h,w,mat,rot=("y",a,[8,y,8]) if a else None,
              only=sides if not a else sides[:4])
# Cross-lapped staves form a stepped barrel with a hot core.
for y,h,w,mat in [(0,.65,11,"steel"),(.55,5,12,"wood"),(.8,.75,12.5,"gold"),(4.35,.65,12.5,"copper"),(5,1,13,"gold")]:
    block(8-w/2,y,3,w,h,10,mat)
    block(3,y,8-w/2,10,h,w,mat,only=["north","south","up"])
block(3.15,6,3.15,9.7,.28,9.7,"ember")
for x in (3.2,11.8):
    block(x,1,1.65,1,4.6,1,"iron")
    for y in (1.2,4.5):block(x+.12,y,1.39,.76,.76,.6,"gold")
block(5.25,1.15,1.2,5.5,4.85,1.15,"brushed")
block(5.6,1.55,1,4.8,4.1,.7,"ribbon","ticker")
# Floating rods and hot embers, no entity or ticking block.
for x,z,y,h in [(2.25,5,6.45,3.65),(12.5,6,7.3,3.8),(4,11,6.6,4.45),(11,11.8,6.5,3.1),
                (5,2.6,6.7,1.45),(10.5,2.7,6.8,1.9),(1.8,9,7,2.8),(13,9,6.3,2.5)]:
    block(x,y,z,1.12,h,1.12,"ember")
    block(x-.04,y+h-.68,z-.04,1.2,.7,1.2,"light")
    block(x,y+.35,z,1.14,.5,1.14,"copper")
block(4.5,7.1,4.5,7,6.1,7,"ember","face")
block(7.5,7.8,4,1,1,1,"gold")
block(6.35,7.4,3.9,3.3,1,1,"velvet")
block(7.6,7.45,3.6,.8,.9,.7,"gold")
block(3,13,3,10,.65,10,"ink")
block(4.45,13.65,4.45,7.1,3.7,7.1,"ink")
block(4.25,13.78,4.25,7.5,1.17,7.5,"velvet")
block(4.2,17.2,4.2,7.6,.45,7.6,"steel")
block(7.35,13.78,3.95,1.3,1.17,.65,"gold")
block(7.67,14.04,3.82,.66,.6,.25,"ribbon")
write("market_display")
