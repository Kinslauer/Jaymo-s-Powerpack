"""Pack ports/superfort/src into dist/superfort-<version>.jar (PORT.md). Run from anywhere: python3 ports/superfort/build_port.py

The same files always give the same jar: entries are sorted and carry one fixed time.
"""
import json
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
SRC = ROOT / 'src'
version = json.loads((SRC / 'fabric.mod.json').read_text())['version']
target = ROOT / 'dist' / f'superfort-{version}.jar'
target.parent.mkdir(exist_ok=True)
files = sorted(p for p in SRC.rglob('*') if p.is_file())
with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED) as jar:
    for p in files:
        entry = zipfile.ZipInfo(p.relative_to(SRC).as_posix(), (2026, 1, 1, 0, 0, 0))
        entry.compress_type = zipfile.ZIP_DEFLATED
        jar.writestr(entry, p.read_bytes())
print(f'Built {target}: {len(files)} entries')
