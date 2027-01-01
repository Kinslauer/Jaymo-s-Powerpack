"""Offline renderer matching SymbioteBbModel: Z*Y*X bone order, its UV flips, inflate, cutout, emissive pass, rest pose."""
import json, math
import numpy as np
from PIL import Image, ImageDraw
from pathlib import Path
R = Path('/tmp/opencode/sym'); WT = Path('/home/deck/.t3/worktrees/jaymos-src/codex-arsenal-sovereigns')
S = 'src/main/resources/assets/jaymospowers/'

def T(v):
    m = np.eye(4); m[:3, 3] = v; return m

def rot(r):
    x, y, z = [math.radians(float(a)) for a in r]
    X = np.array([[1,0,0],[0,math.cos(x),-math.sin(x)],[0,math.sin(x),math.cos(x)]])
    Y = np.array([[math.cos(y),0,math.sin(y)],[0,1,0],[-math.sin(y),0,math.cos(y)]])
    Z = np.array([[math.cos(z),-math.sin(z),0],[math.sin(z),math.cos(z),0],[0,0,1]])
    m = np.eye(4); m[:3,:3] = Z @ Y @ X; return m

def piv(o, r): return T(o) @ rot(r) @ T([-a for a in o])

F = {'north':([0,0,0],[1,0,0],[1,1,0],[0,1,0]), 'south':([1,0,1],[0,0,1],[0,1,1],[1,1,1]),
     'east':([1,0,0],[1,0,1],[1,1,1],[1,1,0]), 'west':([0,0,1],[0,0,0],[0,1,0],[0,1,1]),
     'up':([0,1,0],[1,1,0],[1,1,1],[0,1,1]), 'down':([0,0,1],[1,0,1],[1,0,0],[0,0,0])}

def quads(bb):
    W, H = bb['resolution']['width'], bb['resolution']['height']
    el = {e['uuid']: e for e in bb['elements']}; gr = {g['uuid']: g for g in bb.get('groups', [])}; out = []
    def walk(n, M):
        if isinstance(n, str):
            e = el.get(n)
            if not e or e.get('visibility') is False or 'from' not in e: return
            i = e.get('inflate', 0) or 0
            a = np.minimum(e['from'], e['to']) - i; b = np.maximum(e['from'], e['to']) + i
            m = M @ piv(e.get('origin', [0,0,0]), e.get('rotation', [0,0,0]))
            for f, cs in F.items():
                fo = e['faces'].get(f)
                if not fo or 'uv' not in fo: continue
                u0, v0, u1, v1 = fo['uv']; uv = [[u0,v0],[u1,v0],[u1,v1],[u0,v1]]
                k = int(fo.get('rotation', 0) or 0) % 360 // 90
                if k:
                    q = [0]*4
                    for j in range(4): q[(j+k) & 3] = uv[j]
                    uv = q
                uv = [[u, (v0+v1)-v] for u, v in uv]
                if f in ('east', 'west'): uv = [[(u0+u1)-u, v] for u, v in uv]
                P = np.array([(m @ np.append(a+(b-a)*np.array(c), 1))[:3] for c in cs])
                out.append((P, np.array(uv, float)/[W, H]))
            return
        g = {**gr.get(n['uuid'], {}), **{k: v for k, v in n.items() if k != 'children'}}
        if g.get('visibility') is False: return
        m = M @ piv(g.get('origin', [0,0,0]), g.get('rotation', [0,0,0]) or [0,0,0])
        for c in n.get('children', []): walk(c, m)
    for n in bb['outliner']: walk(n, np.eye(4))
    return out

def draw(qs, tex, em, yaw, size=(300,380), scale=9.5, cy=17, pitch=6, bg=(58,62,70), cx=0):
    w, h = size[0]*2, size[1]*2; scale *= 2
    img = np.full((h, w, 3), bg, float); z = np.full((h, w), -1e9)
    c, s = math.cos(math.radians(yaw)), math.sin(math.radians(yaw)); p = math.radians(pitch)
    V = np.array([[1,0,0],[0,math.cos(p),-math.sin(p)],[0,math.sin(p),math.cos(p)]]) @ np.array([[c,0,s],[0,1,0],[-s,0,c]])
    th, tw = tex.shape[:2]; L = np.array([.35,.75,.55]); L /= np.linalg.norm(L)
    for P, uv in qs:
        q = (P-[cx,cy,0]) @ V.T; n = np.cross(q[1]-q[0], q[3]-q[0]); l = np.linalg.norm(n)
        if l < 1e-9: continue
        n = n/l
        if n[2] < 0: n = -n
        sh = .55+.45*max(0, n @ L)
        sx = w/2+q[:,0]*scale; sy = h/2-q[:,1]*scale
        x0, x1 = max(0,int(sx.min())), min(w-1,int(sx.max())+1); y0, y1 = max(0,int(sy.min())), min(h-1,int(sy.max())+1)
        if x1 < x0 or y1 < y0: continue
        ex, ey, fx, fy = sx[1]-sx[0], sy[1]-sy[0], sx[3]-sx[0], sy[3]-sy[0]; d = ex*fy-ey*fx
        if abs(d) < 1e-6: continue
        X, Y = np.meshgrid(np.arange(x0,x1+1)+.5, np.arange(y0,y1+1)+.5); X -= sx[0]; Y -= sy[0]
        a = (X*fy-Y*fx)/d; b = (ex*Y-ey*X)/d
        ok = (a>=0)&(a<=1)&(b>=0)&(b<=1)
        Z = q[0,2]+a*(q[1,2]-q[0,2])+b*(q[3,2]-q[0,2])
        U = uv[0]+a[...,None]*(uv[1]-uv[0])+b[...,None]*(uv[3]-uv[0])
        tx = np.clip((U[...,0]*tw).astype(int),0,tw-1); ty = np.clip((U[...,1]*th).astype(int),0,th-1)
        t = tex[ty,tx]; zz = z[y0:y1+1,x0:x1+1]; ok &= (t[...,3]>25)&(Z>zz)
        zz[ok] = Z[ok]; col = t[...,:3]*sh
        if em is not None:
            e = em[np.clip((U[...,1]*em.shape[0]).astype(int),0,em.shape[0]-1), np.clip((U[...,0]*em.shape[1]).astype(int),0,em.shape[1]-1)]; al = e[...,3:]/255.; col = col*(1-al)+e[...,:3]*al
        img[y0:y1+1,x0:x1+1][ok] = col[ok]
    return Image.fromarray(np.clip(img,0,255).astype('uint8')).resize(size, Image.LANCZOS)

def form(root, name, yaw, **k):
    root = Path(root); qs = quads(json.load(open(root/S/f'symbiote_models/{name}.bbmodel')))
    d = root/S/'textures/entity/symbiote_models'
    tex = np.array(Image.open(d/f'{name}.png').convert('RGBA')).astype(float)
    ep = d/f'{name}_emissive.png'
    em = np.array(Image.open(ep).convert('RGBA')).astype(float) if ep.exists() else None
    return draw(qs, tex, em, yaw, **k)

def sheet(names, roots, out, yaw=205, cell=(230,290), scale=7.2, cols=6):
    rows = math.ceil(len(names)/cols); k = len(roots)
    im = Image.new('RGB', (cols*cell[0], rows*(k*cell[1]+18)), (40,42,48)); dr = ImageDraw.Draw(im)
    for i, n in enumerate(names):
        x = i % cols*cell[0]; y = i//cols*(k*cell[1]+18); dr.text((x+6,y+3), n, fill='white')
        for j, r in enumerate(roots): im.paste(form(r, n, yaw, size=cell, scale=scale), (x, y+18+j*cell[1]))
    im.save(out)

if __name__ == '__main__':
    allf = [p.stem for p in sorted((R/'orig'/S/'symbiote_models').glob('*.bbmodel')) if p.stem not in ('xanu', 'veyl')]
    for i in range(0, len(allf), 12): sheet(allf[i:i+12], [R/'orig', WT], R/f'ba{i//12}.png')
    print(allf)
