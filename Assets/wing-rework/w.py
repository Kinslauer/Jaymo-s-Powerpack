import sys,subprocess,os; sys.path.insert(0,'/tmp/opencode/sym')
from r import *
J='/home/deck/jaymos-server/jdk/bin/java'; CP=open(R/'cp.txt').read()
rng=np.random.default_rng(3)
def cap(what,open_,t):
    f=R/f'cap_{what}_{open_}_{t}.txt'
    r=subprocess.run([J,'-cp',f'{R}/jt/out2:{CP}','com.jaymospowers.client.power.web.Cap',what,str(open_),str(t),str(f)],capture_output=True,text=True)
    assert 'captured' in r.stdout,(r.stdout[-1500:],r.stderr[-1500:])
    return load(f)
def load(f):
    names={};v={}
    for l in open(f):
        if l[0]=='#': i=int(l.split()[1]); names[i]=l
        else: a=l.split(); v.setdefault(int(a[0]),[]).append([float(x) for x in a[1:]])
    return [(names[i],np.array(v[i])) for i in sorted(v)]
def star(h=128,w=128,teal=True):
    im=np.zeros((h,w,4)); im[...,3]=255; im[...,:3]=[7,16,22]
    n=rng.random((h,w)); im[n>.9,:3]=[24,66,74]; im[n>.965,:3]=[70,170,165]; im[n>.99,:3]=[215,255,245]; return im
def tx(name,what):
    import re
    if 'gateway' in name: return star()
    m=re.search(r'location=jaymospowers:(textures/[\w/\.]+)',name); p={'convergence':'sovereign_convergence_0','sovereign':'sovereign_void_0','void':'sovereign_void_0','infernal':'sovereign_infernal_0','rift':'riftstrider_wings'}.get(what)
    return np.array(Image.open(WT/'src/main/resources/assets/jaymospowers'/(m.group(1) if m else f'textures/entity/{p}.png')).convert('RGBA')).astype(float)
def shot(what,o,t,yaw,size=(700,420),scale=None,cy=0,pitch=6,caps=None):
    B=caps or cap(what,o,t); qs=[];tex=[]
    for n,a in B:
        k=len(tex); tex.append(tx(n,what)); 
        for i in range(0,len(a)-3,4):
            q=a[i:i+4]; uv=q[:,3:5]
            if 'gateway' in n: uv=(q[:,:2]*.35)%1; uv=uv[0]*.999+np.array([[0,0],[.06,0],[.06,.06],[0,.06]])
            qs.append((q[:,:3]*16,uv,k,q[:,5].mean()/255))
    H=max(t.shape[0] for t in tex); W=sum(t.shape[1] for t in tex); sh=np.zeros((H,W,4)); off=[]; x=0
    for t_ in tex: sh[:t_.shape[0],x:x+t_.shape[1]]=t_; off.append((x,t_.shape)); x+=t_.shape[1]
    out=[]
    for P,uv,k,s in qs:
        o_,sp=off[k]; u=np.clip(uv,.001,.999)*[sp[1],sp[0]]+[o_,0]; P=P*[1,-1,1]
        # quads may not be parallelograms: split into small ones by bilinear subdivision
        n=1 if np.linalg.norm(P[0]+P[2]-P[1]-P[3])<.15 else 3
        for a in range(n):
            for b in range(n):
                f=lambda i,j,M:(1-i)*(1-j)*M[0]+i*(1-j)*M[1]+i*j*M[2]+(1-i)*j*M[3]
                c=[(a/n,b/n),((a+1)/n,b/n),((a+1)/n,(b+1)/n),(a/n,(b+1)/n)]
                out.append((np.array([f(i,j,P) for i,j in c]),np.array([f(i,j,u) for i,j in c])/[W,H]))
    allp=np.concatenate([p for p,_ in out]); ext=np.ptp(allp,axis=0)
    sc=scale or min(size[0]/(ext[0]+20),size[1]/(ext[1]+20)); mid=(allp[:,1].max()+allp[:,1].min())/2
    return draw2(out,sh,yaw,size,sc,cy or mid,pitch),ext/16
def draw2(qs,tex,yaw,size,scale,cy,pitch):
    # triangles, general
    w,h=size[0]*2,size[1]*2; scale*=2; img=np.full((h,w,3),(58,62,70),float); z=np.full((h,w),-1e9)
    c,s=math.cos(math.radians(yaw)),math.sin(math.radians(yaw)); p=math.radians(pitch)
    V=np.array([[1,0,0],[0,math.cos(p),-math.sin(p)],[0,math.sin(p),math.cos(p)]])@np.array([[c,0,s],[0,1,0],[-s,0,c]])
    th,tw=tex.shape[:2]; L=np.array([.3,.8,.5]); L/=np.linalg.norm(L)
    for P,uv in qs:
        q=(P-[0,cy,0])@V.T
        for t in((0,1,2),(0,2,3)):
            a,b,c_=q[list(t)]; U=uv[list(t)]; n=np.cross(b-a,c_-a); l=np.linalg.norm(n)
            if l<1e-9: continue
            sh=.6+.4*abs(n@L)/l; X=w/2+np.array([a[0],b[0],c_[0]])*scale; Y=h/2-np.array([a[1],b[1],c_[1]])*scale
            x0,x1=max(0,int(X.min())),min(w-1,int(X.max())+1); y0,y1=max(0,int(Y.min())),min(h-1,int(Y.max())+1)
            if x1<x0 or y1<y0: continue
            d=(X[1]-X[0])*(Y[2]-Y[0])-(Y[1]-Y[0])*(X[2]-X[0])
            if abs(d)<1e-6: continue
            gx,gy=np.meshgrid(np.arange(x0,x1+1)+.5,np.arange(y0,y1+1)+.5)
            b1=((gx-X[0])*(Y[2]-Y[0])-(gy-Y[0])*(X[2]-X[0]))/d; b2=((X[1]-X[0])*(gy-Y[0])-(Y[1]-Y[0])*(gx-X[0]))/d; b0=1-b1-b2
            ok=(b0>=-1e-6)&(b1>=-1e-6)&(b2>=-1e-6); Z=b0*a[2]+b1*b[2]+b2*c_[2]
            u=b0*U[0,0]+b1*U[1,0]+b2*U[2,0]; v=b0*U[0,1]+b1*U[1,1]+b2*U[2,1]
            T_=tex[np.clip((v*th).astype(int),0,th-1),np.clip((u*tw).astype(int),0,tw-1)]; zz=z[y0:y1+1,x0:x1+1]; ok&=(T_[...,3]>25)&(Z>zz)
            zz[ok]=Z[ok]; img[y0:y1+1,x0:x1+1][ok]=(T_[...,:3]*sh)[ok]
    return Image.fromarray(np.clip(img,0,255).astype('uint8')).resize(size,Image.LANCZOS)
def grid(items,out,cols=3,size=(620,400)):
    im=Image.new('RGB',(cols*size[0],math.ceil(len(items)/cols)*size[1])); dr=ImageDraw.Draw(im)
    for i,it in enumerate(items):
        g,e=shot(*it[:4],size=size,**(it[4] if len(it)>4 else {})); x,y=i%cols*size[0],i//cols*size[1]; im.paste(g,(x,y)); dr.text((x+5,y+4),f'{it[0]} open={it[1]} t={it[2]} yaw={it[3]} span={e[0]:.1f} (model blocks)',fill='white')
    im.save(R/out)
if __name__=='__main__':
    grid([('xanu',1,0,0),('xanu',1,11,0),('xanu',1,32,40),('convergence',1,0,0),('void',1,0,0),('infernal',1,0,0),('rift',1,0,0),('convergence',0,0,30,{'scale':12}),('void',0,0,30,{'scale':12})],sys.argv[1])
