"""The Costume Table's pieces (costume/CostumeDesign's cuts and head pieces, the capes, the suit editor's pieces and the
metal plates), each drawn here at the uniforms' quality: its own layered cubes, twice the detail (a 128-unit UV space on
256-pixel sheets), up to four passes (primary dye, secondary dye, trim colour, undyed), shading drawn on purpose and never
random. Our own art; ideas only from Powerborne (All Rights Reserved) and Assassin's Creed.

    python3 -I tools/gen_costume_models.py [--preview out.png]

The pieces live in tools/costume_gen (core: shades, painters, cubes, layout, the Java and the preview; then one module
per group). Writes textures/entity/costume/{suit,mask}/<name>[_slim]_<pass>.png (only the passes a piece uses), the
capes' and kit's sheets, the plate sheet, and the generated client/costume/CostumeMesh.java (the cubes, which passes
each piece has and which parts of the skin each cut covers). With --preview, draws every cut and head piece, wide and
slim, from three sides off the written sheets, laid out exactly as the game lays a box's faces.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from costume_gen import core, uniforms  # noqa: E402

GROUPS = [uniforms]
for _name in ("cuts", "masks", "slingers", "capes", "kit"):
    try:
        GROUPS.append(__import__("costume_gen." + _name, fromlist=[_name]))
    except ModuleNotFoundError as e:
        if e.name != "costume_gen." + _name:
            raise


def main():
    t = {"suits": [], "masks": [], "methods": [], "suit_passes": {}, "mask_passes": {}, "cape_passes": {}, "kit_passes": {},
         "covers": {}}
    built, looks = {}, []
    for g in GROUPS:
        for name, make in getattr(g, "SUITS", {}).items():
            t["suits"].append(name)
            cover, made = [], []
            for slim in (False, True):
                cubes = make(slim)
                core.pack(cubes)
                made.append((slim, cubes, core.paint(cubes)))
            both = core.used(made[0][2]) | core.used(made[1][2])
            for slim, cubes, images in made:
                tag = name + ("_slim" if slim else "")
                t["suit_passes"][name] = t["suit_passes"].get(name, 0) | core.save(images, "suit", tag, both)
                tears = core.tear_mask(cubes, images)
                core.save_tears(tears, "suit", tag)
                cover.append([core.coverage_torn(cubes, images, tears, st) for st in range(4)])
                t["methods"].append(core.java_method(core.camel(name, slim), cubes, slim))
                built[("suit", tag)] = cubes
            t["covers"][name] = cover
        for name, make in getattr(g, "MASKS", {}).items():
            t["masks"].append(name)
            cubes = make()
            core.pack(cubes)
            images = core.paint(cubes)
            t["mask_passes"][name] = core.save(images, "mask", name)
            core.save_tears(core.tear_mask(cubes, images), "mask", name)
            t["methods"].append(core.java_method(core.camel(name), cubes, False))
            built[("mask", name)] = cubes
        if hasattr(g, "write"):
            g.write(t)
        looks += getattr(g, "LOOKS", [])
    core.write_java(t)
    print("suits", t["suit_passes"])
    print("masks", t["mask_passes"])
    print("capes", t["cape_passes"], "kit", t["kit_passes"])
    print("covers", t["covers"])
    if "--preview" in sys.argv:
        out = sys.argv[sys.argv.index("--preview") + 1]
        only = sys.argv[sys.argv.index("--only") + 1].split(",") if "--only" in sys.argv else None
        if only:
            looks = [lk for lk in looks if (lk[0] or "").split("_slim")[0] in only or (lk[1] or "") in only]
        core.preview(built, looks, out)


if __name__ == "__main__":
    main()
