#!/usr/bin/env python3
"""Turns the shot files into orders for the spot you picked.

    python3 place.py OX OY OZ OUTDIR

OX OY OZ is the block the keeper's path starts from: the middle of the yard, at foot height,
with the sea to the north (towards smaller z). In the shot files {x,y,z} is measured from there,
and {eye;target} is a camera point for `path`.
Tested as a text tool only. The orders themselves have never run in the game.
"""
import re, sys, pathlib
ORDERS = {'wait','cmd','cam','path','on','camoff','view','track','face','fov','hud','key','keys','near','pos','shot','rec','stop','java','pov','noglow','quit'}
NUM = r'-?\d+(?:\.\d+)?'
ONE = re.compile(r'\{(%s),(%s),(%s)\}' % (NUM, NUM, NUM))
TWO = re.compile(r'\{(%s),(%s),(%s);(%s),(%s),(%s)\}' % ((NUM,) * 6))
def main():
    ox, oy, oz = (float(v) for v in sys.argv[1:4]); out = pathlib.Path(sys.argv[4]); out.mkdir(parents=True, exist_ok=True)
    num = lambda v: ('%.2f' % v).rstrip('0').rstrip('.')
    for f in sorted((pathlib.Path(__file__).parent / 'shots').glob('*.txt')):
        lines = []
        for n, line in enumerate(f.read_text().splitlines(), 1):
            if not line.strip() or line.startswith('#'): continue
            whole = line.split()[1] in ('fill', 'setblock') if line.startswith('cmd ') else False
            def add(g): 
                # the drawn yard has its blocks centred on whole numbers; the game's start there. Everything but blocks moves half a block.
                half = 0 if whole else .5
                v = [float(a) + o for a, o in zip(g, (ox + half, oy, oz + half))]
                return [str(int(a)) if whole else num(a) for a in v]
            line = TWO.sub(lambda m: ','.join(add(m.groups()[:3]) + add(m.groups()[3:])), line)
            line = ONE.sub(lambda m: ' '.join(add(m.groups())), line)
            if line.split()[0] not in ORDERS: sys.exit(f'{f.name} line {n}: not an order the rig knows: {line}')
            lines.append(line)
        (out / f.name).write_text('\n'.join(lines) + '\n')
    print('placed', len(list(out.glob('*.txt'))), 'files in', out)
main()
