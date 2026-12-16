"""Bake only exposed voxels. Adjacent solids never emit a shared plane."""
import json
from itertools import product
from pathlib import Path
root=Path("src/main/resources/assets/bruzeconomy")
tiles="ink gold iron lamp copper ember wine oak face dial coin glass book slats trim band".split()
cells={}

def box(x,y,z,w,h,d,material,front=None):
    for point in product(range(x,x+w),range(y,y+h),range(z,z+d)):
        assert all(0<=v<16 for v in point),point
        assert point not in cells,point
        cells[point]=(material,front)

def build(name):
    surfaces={}
    for p,(tile,front) in cells.items():
        for axis,pair in enumerate([("west","east"),("down","up"),("north","south")]):
            for sign,side in enumerate(pair):
                neighbor=list(p)
                neighbor[axis]+=2*sign-1
                if tuple(neighbor) in cells:continue
                material=front if front and side=="north" else tile
                key=(axis,p[axis]+sign,side,material)
                surfaces.setdefault(key,set()).add(tuple(x for i,x in enumerate(p) if i!=axis))
    elements=[]
    seen=set()
    for (axis,plane,side,material),points in sorted(surfaces.items()):
        while points:
            x,y=min(points)
            w=h=1
            while (x+w,y) in points:w+=1
            while all((x+i,y+h) in points for i in range(w)):h+=1
            for u,v in product(range(x,x+w),range(y,y+h)):
                points.remove((u,v))
                square=axis,plane,u,v
                assert square not in seen,"overlapping faces"
                seen.add(square)
            start=[x,y];end=[x+w,y+h]
            start.insert(axis,plane);end.insert(axis,plane)
            index=tiles.index(material)
            u,v=index%4*4,index//4*4
            face=dict(texture="#details",uv=[u,v,u+4,v+4])
            if material in ("ember","lamp","face"):
                face["neoforge_data"]={"block_light":13}
            elements.append({"from":start,"to":end,"faces":{side:face}})
    model=dict(parent="minecraft:block/block",textures=dict(particle="bruzeconomy:block/details",details="bruzeconomy:block/details"),
               elements=elements,display=dict(gui=dict(rotation=[26,218,0],scale=[.65]*3)))
    (root/f"models/block/{name}.json").write_text(json.dumps(model,separators=(',',':')).replace('},{"from"', '},\n{"from"')+'\n')
    print(name,len(elements),"quads,",len(seen),"unique exposed voxel faces")
    cells.clear()

# Square brass till, two lantern columns, enamel badge and stacks on an open counter.
box(1,0,1,14,2,14,"iron")
box(1,2,1,14,6,14,"oak")
box(0,8,0,16,1,16,"gold")
box(1,9,1,14,1,14,"wine")
box(3,3,0,5,4,1,"copper","dial")
box(9,4,0,4,2,1,"gold","trim")
for x in (1,13):
    box(x,2,0,2,6,1,"copper","lamp")
    box(x,10,12,2,5,2,"iron")
box(1,15,12,14,1,2,"gold")
box(5,10,11,6,5,3,"oak","coin")
for x,z,h in ((3,5,2),(7,6,4),(10,3,1)):
    box(x,10,z,3,h,3,"band")
build("vendor")

# Brass-hooped timber bath, eight-pixel face, floating blaze rods and stovepipe.
box(2,0,2,12,1,12,"iron")
box(2,1,2,12,4,12,"slats")
box(1,5,1,14,1,14,"gold")
box(6,1,1,4,4,1,"wine","book")
box(4,6,4,8,6,8,"ember","face")
box(2,12,2,12,1,12,"ink")
box(4,13,4,8,1,8,"wine")
box(4,14,4,8,2,8,"ink")
box(7,13,3,2,1,1,"gold")
for x,z,y in ((1,5,7),(13,8,8),(3,1,7),(11,2,7)):
    box(x,y,z,2,3,2,"ember")
    box(x,y+3,z,2,1,2,"lamp")
build("market_display")
