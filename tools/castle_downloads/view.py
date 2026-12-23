"""Draw a cut (from cut_land.py's .cut.npz) as an isometric picture. python3 view.py <name> <out.png> <render.py's folder>"""
import sys, json, numpy as np
sys.path.insert(0, sys.argv[3])
from render import colour, shade
from PIL import Image, ImageDraw
A = np.load(sys.argv[1] + '.cut.npz')['sub']; st = json.load(open(sys.argv[1] + '.cutstates.json'))
S = A > 0; P = np.pad(S, 1); up = ~P[2:, 1:-1, 1:-1]; so = ~P[1:-1, 2:, 1:-1]; ea = ~P[1:-1, 1:-1, 2:]
ys, zs, xs = np.nonzero(S & (up | so | ea)); o = np.lexsort((xs, ys, xs + zs)); H, D, W = A.shape
sw, sh = (W + D) * .866, (W + D) * .5 + H; k = min(1560 / sw, 1100 / sh)
im = Image.new('RGB', (1600, 1140), (214, 226, 236)); d = ImageDraw.Draw(im); ox = 20 + D * .866 * k + (1560 - sw * k) / 2; oy = 20 + H * k + (1100 - sh * k) / 2
Q = lambda x, y, z: (ox + (x - z) * .866 * k, oy + ((x + z) * .5 - y) * k)
cs = {}
for i in o:
    y, z, x = int(ys[i]), int(zs[i]), int(xs[i]); v = int(A[y, z, x])
    if v not in cs: cs[v] = [shade(colour(st[v].split('[')[0]), f) for f in (1.08, .8, .62)]
    c = cs[v]
    if up[y, z, x]: d.polygon([Q(x, y+1, z), Q(x+1, y+1, z), Q(x+1, y+1, z+1), Q(x, y+1, z+1)], fill=c[0])
    if so[y, z, x]: d.polygon([Q(x, y, z+1), Q(x+1, y, z+1), Q(x+1, y+1, z+1), Q(x, y+1, z+1)], fill=c[1])
    if ea[y, z, x]: d.polygon([Q(x+1, y, z), Q(x+1, y, z+1), Q(x+1, y+1, z+1), Q(x+1, y+1, z)], fill=c[2])
im.save(sys.argv[2])
