import sys, os, zlib, glob, collections
src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
by = collections.defaultdict(dict)
for p in glob.glob(os.path.join(src, '*.nbt')):
    b = os.path.basename(p); reg, i = b[:b.index('.mca') + 4], int(b.split('.mca.')[1].split('.')[0])
    by[reg][i] = zlib.compress(open(p, 'rb').read())
for reg, cs in by.items():
    header = bytearray(8192); body = bytearray(); sector = 2
    for i, d in sorted(cs.items()):
        payload = len(d).to_bytes(4, 'big')[:0] + (len(d) + 1).to_bytes(4, 'big') + b'\x02' + d
        pad = (-len(payload)) % 4096; payload += b'\0' * pad; cnt = len(payload) // 4096
        header[i*4:i*4+4] = sector.to_bytes(3, 'big') + bytes([cnt]); body += payload; sector += cnt
    open(os.path.join(out, reg), 'wb').write(bytes(header) + bytes(body))
print('regions', len(by))
