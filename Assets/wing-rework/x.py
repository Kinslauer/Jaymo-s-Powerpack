import sys; sys.path.insert(0,'/tmp/opencode/sym')
from r import *
def sample(keys,t):
    ks=sorted((k['time'],[float(k['data_points'][0][a]) for a in 'xyz']) for k in keys)
    for (a,u),(b,v) in zip(ks,ks[1:]):
        if a<=t<=b: f=(t-a)/max(b-a,1e-6); return [u[i]+(v[i]-u[i])*f for i in range(3)]
    return ks[-1][1]
def posed(bb,anim,t):
    """Adds an animation's rotations to the bones (the game adds them to the bone's own)."""
    bb=json.loads(json.dumps(bb)); A=[a for a in bb['animations'] if a['name']==anim][0]; t=t*A['length']
    for g in bb['groups']:
        an=A['animators'].get(g['uuid'])
        if an:
            k=[q for q in an['keyframes'] if q['channel']=='rotation']
            if k: g['rotation']=[x+y for x,y in zip(g.get('rotation') or [0,0,0],sample(k,t))]
    return bb
def xanu(views,out,root=WT,size=(420,560),scale=11.5,cy=22):
    d=Path(root)/S/'textures/entity/symbiote_models'; bb=json.load(open(Path(root)/S/'symbiote_models/xanu.bbmodel'))
    tex=np.array(Image.open(d/'xanu.png').convert('RGBA')).astype(float); em=np.array(Image.open(d/'xanu_emissive.png').convert('RGBA')).astype(float)
    im=Image.new('RGB',(size[0]*len(views),size[1]))
    for i,(an,t,yaw,*p) in enumerate(views): im.paste(draw(quads(posed(bb,an,t)),tex,em,yaw,size=size,scale=scale,cy=cy,pitch=p[0] if p else 6),(i*size[0],0))
    im.save(R/out)
if __name__=='__main__': xanu([('idle',0,180),('idle',.25,145),('walk',.4,90),('idle',.6,20)],'xanu_now.png')
