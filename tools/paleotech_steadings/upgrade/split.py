import sys, os, zlib, glob
src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True); n = 0
for p in glob.glob(os.path.join(src, 'r.*.mca')):
    f = open(p, 'rb').read()
    for i in range(1024):
        off = int.from_bytes(f[i*4:i*4+3], 'big')
        if not off: continue
        o = off * 4096; ln = int.from_bytes(f[o:o+4], 'big'); comp = f[o+4]
        data = f[o+5:o+4+ln]
        data = zlib.decompress(data) if comp == 2 else __import__('gzip').decompress(data)
        open(os.path.join(out, f'{os.path.basename(p)}.{i}.nbt'), 'wb').write(data); n += 1
print('chunks', n)
