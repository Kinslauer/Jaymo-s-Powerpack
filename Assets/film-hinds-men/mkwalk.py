# mkwalk.py NAME BAITZ CAMZ STARTZ [SPEED] [DY] [k=v ...]  (hold=1 keeps them on the bait, cy camera height, ty tz aim, fov, bx bait x list, ticks, dusk clock) : writes the walking test's orders for the yard at -1532 72 -2232
import sys
name,bz,cz,sz=sys.argv[1],float(sys.argv[2]),float(sys.argv[3]),float(sys.argv[4]); speed=sys.argv[5] if len(sys.argv)>5 else "0.23"; ddy=float(sys.argv[6]) if len(sys.argv)>6 else -2
K=dict(v.split("=") for v in sys.argv[7:]); g=lambda k,d:K.get(k,d); T=int(g("ticks","400"))
ox,oy,oz=-1531.5,72,-2231.5
p=lambda x,y,z:"%.2f %.2f %.2f"%(ox+x,oy+y,oz+z)
L=["java Stop","cmd gamemode creative @p","cmd tick rate 20","java HindClear","java Wipe","java HindBlood clear","cmd time set "+g("clock","18000"),"cmd weather clear","cmd tp @p "+p(-7,0,8)]
men=[("cap",0.3,0,'jaymoskingdoms:iron_scimitar'),("bos",-1.5,1,'minecraft:iron_axe'),("har",2.0,1,None),("h0",-2.5,2.5,None),("h1",-0.8,2.5,None),("h2",0.9,2.5,None),("h3",2.6,2.5,None),("h4",-1.6,4,None),("h5",1.6,4,None)]
common='"jaymoskingdoms.rival_rolled","jaymoskingdoms.tale_book_rolled","hind"'
for t,x,b,w in men:
    eq=',equipment:{mainhand:{id:"%s",count:1}},drop_chances:{mainhand:0.0f}'%w if w else ''
    L.append('cmd summon minecraft:drowned %s {Tags:[%s,"%s"],PersistenceRequired:1b,Rotation:[0f,0f],Health:20f,attributes:[{id:"minecraft:max_health",base:20},{id:"minecraft:movement_speed",base:%s},{id:"minecraft:follow_range",base:64}]%s}'%(p(x,ddy,sz-b),common,t,speed,eq))
L+=["view third","java HindView","fov "+g("fov","62"),"cam %s %s"%(p(float(g("cx","0.5")),float(g("cy","0.9")),cz),p(float(g("tx","0.5")),float(g("ty","1.2")),float(g("tz",str(cz-12))))),"hud off","wait 20"]
import math

for bx in g("bx","0").split(","):

    pass
    L.append('cmd summon minecraft:villager %s {Tags:["hind","bait"],NoAI:1b,Silent:1b,PersistenceRequired:1b,Health:200f,attributes:[{id:"minecraft:max_health",base:200}]}'%p(float(bx),0,bz))
if g("post","0")=="1":
    X,Z=math.floor(ox+float(g("cx","0.5"))),math.floor(oz+cz); Y=72+int(g("posty","1")); L.append("cmd fill %d %d %d %d %d %d minecraft:barrier keep"%(X,Y,Z,X,Y+1,Z)); END=["cmd fill %d %d %d %d %d %d minecraft:air replace minecraft:barrier"%(X,Y,Z,X,Y+1,Z)]
else: END=[]
L+=(["java HindHunt 72 -2259 -2253 "+g("sea","1.2")] if g("hold","0")=="1" else ["java HindHunt off"])+["java HindWalk %s %d"%(name,T),"cmd tick rate 10","wait 2","rec "+name,"wait %d"%T,"stop","java HindHunt off","cmd tick rate 20",*END,"java HindSay 60","camoff","hud on"]
print("\n".join(L))
