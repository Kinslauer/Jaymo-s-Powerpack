"""Turns Ragdoll Deaths' measured rigs (Frostfleee Library Modules' frostfleeelib/rigs.json, MIT) into the plain lines
Jaymo's Kitchen reads (kitchen/src/main/resources/jaymoskitchen/ragdoll/measured_rigs.txt, see RagdollRig#measured).

Usage: python3 -I tools/ragdoll_rigs/convert_rigs.py <rigs.json> <out.txt>

Only bodies that fit one of our shapes are kept: a person (a body, two legs, a head, arms if it has them) or a
four-legged beast (a body, two front and two hind legs, a head if it has one). Everything is turned into our body
space (feet at y = 0, facing +Z, its right toward -X): theirs faces -Z with its right toward +X.

A line: id width height shape, then one group a part:
  T cx cy cz hx hy hz mass              the trunk: middle and half sizes
  H cx cy cz hx hy hz px py pz mass     the head, and where it hangs from (the neck)
  <limb> px py pz hx hz len over mass   a limb (RA LA RL LL for a person, FR FL BR BL for a beast): where it hangs from,
                                        its half thickness across and front to back, how far it reaches below that
                                        point, how far its box reaches above it
"""
import json
import math
import sys


def matrix(q):
    x, y, z, w = q
    return [
        [1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 2 * (x * z + w * y)],
        [2 * (x * y + w * z), 1 - 2 * (x * x + z * z), 2 * (y * z - w * x)],
        [2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y)],
    ]


def apply(m, v):
    return [sum(m[r][c] * v[c] for c in range(3)) for r in range(3)]


def ours(v):
    return [-v[0], v[1], -v[2]]


def halves(part):
    """The part's half sizes along the mob's axes, as it is turned at rest."""
    m = matrix(part['pose'][3:7])
    h = [part['hx'], part['hy'], part['hz']]
    return [sum(abs(m[r][c]) * h[c] for c in range(3)) for r in range(3)]


def centre(part):
    return ours(part['pose'][0:3])


def pivot(rig, child):
    """Where part `child` hangs from its parent, in our space: the parent's side of their joint."""
    parts = rig['parts']
    for link in rig['links']:
        if link['b'] == child:
            a = parts[link['a']]
            local = link['frame'][0:3]
            p = a['pose']
            return ours([p[i] + d for i, d in enumerate(apply(matrix(p[3:7]), local))])
        if link['a'] == child:
            b = parts[link['b']]
            local = link['frame'][9:12]
            p = b['pose']
            return ours([p[i] + d for i, d in enumerate(apply(matrix(p[3:7]), local))])
    return None


def limb(rig, i):
    """
    A limb as it hangs: where from, half thickness (across, front to back), reach below and above that point. The point
    is on the limb's own axis (its local y) level with its joint: some models turn a limb about a point off the limb
    (the iron golem's arms swing from its middle, its legs and a wolf's from a pixel aside), which a limb of ours can't.
    """
    part = rig['parts'][i]
    local = None
    for link in rig['links']:
        if link['b'] == i:
            local = link['frame'][9:12]
        elif link['a'] == i:
            local = link['frame'][0:3]
    hy = part['hy']
    ay = max(-hy, min(hy, local[1] if local else -hy))
    p = part['pose']
    at = ours([p[k] + d for k, d in enumerate(apply(matrix(p[3:7]), [0.0, ay, 0.0]))])
    return at, part['hx'], part['hz'], hy + abs(ay), hy - abs(ay)


def side(key):
    leaf = key.split('/')[-1]
    if leaf.startswith('right'):
        return 'R'
    if leaf.startswith('left'):
        return 'L'
    return None


def fmt(v):
    return ('%.4f' % v).rstrip('0').rstrip('.') if abs(v) >= 1e-5 else '0'


def convert(rig):
    parts = rig['parts']
    roles = {}
    for i, p in enumerate(parts):
        roles.setdefault(p['role'], []).append(i)
    bodies = roles.get('BODY', [])
    if not bodies:
        return None
    trunk = max(bodies, key=lambda i: parts[i]['hx'] * parts[i]['hy'] * parts[i]['hz'])
    head = roles.get('HEAD', [None])[0]
    groups = []
    tc, th = centre(parts[trunk]), halves(parts[trunk])
    groups.append(['T', *tc, *th, parts[trunk]['massShare']])
    if head is not None:
        hc, hh = centre(parts[head]), halves(parts[head])
        hp = pivot(rig, head) or [hc[0], hc[1] - hh[1], hc[2]]
        groups.append(['H', *hc, *hh, *hp, parts[head]['massShare']])

    def limbs(role, names):
        found = {}
        for i in roles.get(role, []):
            s = side(parts[i]['key'])
            if s and s not in found:
                found[s] = i
        if set(found) != {'R', 'L'}:
            return False
        for s, name in zip(('R', 'L'), names):
            at, hx, hz, reach, over = limb(rig, found[s])
            if at is None:
                return False
            groups.append([name, *at, hx, hz, reach, over, parts[found[s]]['massShare']])
        return True

    if len(roles.get('FRONT_LEG', [])) == 2 and len(roles.get('HIND_LEG', [])) == 2 and not roles.get('MID_LEG'):
        if not (limbs('FRONT_LEG', ('FR', 'FL')) and limbs('HIND_LEG', ('BR', 'BL'))):
            return None
        shape = 'QUADRUPED'
    elif len(roles.get('LEG', [])) == 2 and head is not None and not roles.get('WING'):
        if not limbs('LEG', ('RL', 'LL')):
            return None
        if len(roles.get('ARM', [])) == 2 and not limbs('ARM', ('RA', 'LA')):
            return None
        shape = 'HUMANOID'
    else:
        return None
    out = [rig['id'], fmt(rig['width']), fmt(rig['height']), shape]
    for g in groups:
        out.append(' '.join([g[0]] + [fmt(v) for v in g[1:]]))
    return ' | '.join(out)


def main():
    rigs = json.load(open(sys.argv[1]))
    lines = []
    for rig in rigs:
        if rig['id'].endswith('#knees'):
            continue
        line = convert(rig)
        if line:
            lines.append(line)
    with open(sys.argv[2], 'w') as f:
        f.write('# Measured from vanilla models by Frostfleee for Ragdoll Deaths (MIT, see LICENSE_ragdoll_deaths); converted by\n')
        f.write('# tools/ragdoll_rigs/convert_rigs.py. One body a line: id | width | height | shape | parts (see RagdollRig#measured).\n')
        for line in lines:
            f.write(line + '\n')
    print(len(lines), 'rigs')


main()
