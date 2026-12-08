"""Unpack Fiery Combat's .mcaddon (and its .brarchive bundles) into a folder: python3 -I unpack.py <out-dir>."""
import io
import os
import struct
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))


def brarchive(data, out):
    count = struct.unpack_from('<I', data, 8)[0]
    base = 16 + 256 * count
    for i in range(count):
        entry = 16 + 256 * i
        name = data[entry + 1:entry + 1 + data[entry]].decode()
        offset, size = struct.unpack_from('<II', data, entry + 248)
        path = os.path.join(out, name)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'wb') as f:
            f.write(data[base + offset:base + offset + size])


def main(out):
    with zipfile.ZipFile(os.path.join(HERE, 'upstream.mcaddon')) as addon:
        for pack in addon.namelist():
            short = 'bp' if ' BP' in pack else 'rp'
            with zipfile.ZipFile(io.BytesIO(addon.read(pack))) as inner:
                for name in inner.namelist():
                    if name.endswith('/'):
                        continue
                    data = inner.read(name)
                    if name.endswith('.brarchive'):
                        rel = name.replace('__brarchive/', '')[:-len('.brarchive')]
                        brarchive(data, os.path.join(out, short, rel))
                    else:
                        path = os.path.join(out, short, name)
                        os.makedirs(os.path.dirname(path), exist_ok=True)
                        with open(path, 'wb') as f:
                            f.write(data)


if __name__ == '__main__':
    main(sys.argv[1])
