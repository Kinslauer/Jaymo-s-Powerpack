"""What tools/chimera_armour.py and tools/chimera_eastern.py share: theblackchimera's Bedrock cubes as project cubes, and
a worn geometry baked into the six moving limbs BlossomArmourLayer hangs on its wearer."""
import bbmodel_bake
import gen_guns_geckolib as bb

LIMBS = ('head', 'body', 'rightArm', 'leftArm', 'rightLeg', 'leftLeg')


def cube(c):
    e = bb.frontier_cube(c, (0, 0, 0), (0, 0, 0), 1)
    if c.get('mirror') and isinstance(c['uv'], list):
        faces = e['faces']
        faces['east'], faces['west'] = faces['west'], faces['east']
        for face in faces.values():
            u, v, x, y = face['uv']
            face['uv'] = [x, v, u, y]
    return e


def mesh(model, geo, skin):
    """(the baked mesh, its atlas), each bone at the geometry's own pivot."""
    desc = geo['description']
    size = desc['texture_width'], desc['texture_height']
    nodes = {}
    roots = []
    for b in geo['bones']:
        x, y, z = b['pivot']
        i, j, k = b.get('rotation', (0, 0, 0))
        pieces = [cube(c) for c in b.get('cubes', [])]
        nodes[b['name']] = bb.group(b['name'], (-x, y, z), pieces, (-i, -j, k))
    for b in geo['bones']:
        parent = nodes.get(b.get('parent'))
        (parent['children'] if parent else roots).append(nodes[b['name']])
    project = bb.project(model, roots, [bb.texture_entry(model, skin, size)], size)
    out, atlas, _ = bbmodel_bake.bake(project)
    return out, atlas


def on_limb(bone):
    """A root bone hung on the limb it is named for: the renderer supplies the limb's animated pivot."""
    assert bone['name'] in LIMBS, bone['name']
    bone['pivot'][:2] = [0, 0]
