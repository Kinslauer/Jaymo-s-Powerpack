"""Ports Immersive Pillagers' places (GNU GPL v3, by Conczin; github.com/Luke100000/ImmersivePillagers, branch 26.2) into
Jaymo's Kingdoms (also GPL v3) as more illager sites (Andy's pick, 2026-12-23: "Add all of them to the illager places,
with our people put in and their loot"; Andy has Conczin's permission to port his mods).

    python -I tools/immersive_pillagers_sites.py <checkout of ImmersivePillagers, branch 26.2>

What it writes (all under kingdoms/src/main/resources/data/jaymoskingdoms unless said):
- structure/illager_sites/<name>.nbt: his templates (kept at their DataVersion, so the game upgrades them), with his mobs
  taken out (their spots kept as posts, below), his Reinforced Chest as ours (its own "locked" state dropped: our lock is
  put on when the place's people move in), and every container pointed at our tables: a raider camp's and a lab's at the
  "unheld" junk until its people are in (IllagerSites gives them their people's loot then), a lab's or camp's reinforced
  chest at the cache junk (it becomes a locked evoker's cache), the buried remains' barrels and suspicious sand at our
  remains tables for good (nobody lives in remains).
- worldgen/structure, template_pool, structure_set/illager_sites/*: his, renamed, with our salts.
- tags/worldgen/biome/illager_sites/<name>.json: his biome lists. The names are added to
  tags/worldgen/structure/illager_sites.json, and to OURS in tools/illager_sites_port.py's run (keep that list in step).
- kingdoms/src/main/java/com/jaymoskingdoms/RaiderSitePosts.java: where his mobs stood in each template (and what they
  were), for IllagerSites to settle its dwellers there.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import illager_sites_port as P  # noqa: E402  (its NBT reader and writer, its post rules)

ROOT = P.ROOT
DATA = P.DATA
NS = P.NS
JAVA = os.path.join(ROOT, "kingdoms", "src", "main", "java", "com", "jaymoskingdoms", "RaiderSitePosts.java")
SALT_SHIFT = 11
# his structure -> our name; his templates -> ours
NAMES = {"camp": "raider_camp", "lab": "raider_lab", "desert_lab": "desert_raider_lab", "snow_lab": "snow_raider_lab",
         "remains": "buried_remains", "remains_desert": "desert_buried_remains"}
TEMPLATES = {"camp": "raider_camp", "lab": "raider_lab", "desert_lab": "desert_raider_lab", "snow_lab": "snow_raider_lab",
             "remains_desert_0": "desert_buried_remains"}
TEMPLATES.update({"remains_%d" % i: "buried_remains_%d" % i for i in range(5)})
# his tables -> ours
JUNK = "%s:chests/illager_sites/" % NS
TABLES = {
    "camp_chest": JUNK + "unheld_camp", "camp_barrel": JUNK + "unheld_camp",
    "lab_barrel": JUNK + "unheld_camp", "desert_lab_barrel": JUNK + "unheld_camp", "snow_lab_barrel": JUNK + "unheld_camp",
    "desert_lab_chest": JUNK + "unheld_camp", "snow_lab_chest": JUNK + "unheld_camp",
    "camp_reinforced": JUNK + "unheld_cache", "lab_reinforced": JUNK + "unheld_cache",
    "desert_lab_reinforced": JUNK + "unheld_cache", "snow_lab_reinforced": JUNK + "unheld_cache",
    "remains_research": "%s:chests/buried_remains_notes" % NS, "remains_container": "%s:chests/buried_remains" % NS,
    "remains": "%s:archaeology/buried_remains" % NS,
}
# his undead illagers stood where living ones will (our labs are the living evokers')
UNDEAD = {"immersive_pillagers:undead_pillager": "minecraft:pillager", "immersive_pillagers:undead_vindicator": "minecraft:vindicator",
          "immersive_pillagers:undead_evoker": "minecraft:evoker"}
# beasts of his that stay: the camp's horses (a camp's stock), its armour stand
KEEP = P.KEEP | {"minecraft:horse"}


def fix_blocks(root, name):
    """His reinforced chest as ours, without its "locked" state; containers at our tables. Returns containers changed."""
    for st in root["palette"].v[1]:
        if st.v["Name"].v == "immersive_pillagers:reinforced_chest":
            st.v["Name"] = P.Tag(P.STRING, "%s:reinforced_chest" % NS)
            props = st.v.get("Properties")
            if props is not None:
                props.v.pop("locked", None)
        elif not st.v["Name"].v.startswith("minecraft:"):
            raise SystemExit("%s: unhandled block %s" % (name, st.v["Name"].v))
    n = 0
    for b in root["blocks"].v[1]:
        nb = b.v.get("nbt")
        if nb is None:
            continue
        if nb.v.get("id") is not None and nb.v["id"].v == "immersive_pillagers:reinforced_chest":
            nb.v["id"] = P.Tag(P.STRING, "%s:reinforced_chest" % NS)
        if "LootTable" in nb.v:
            key = nb.v["LootTable"].v.split("/")[-1]
            nb.v["LootTable"] = P.Tag(P.STRING, TABLES[key])
            n += 1
    return n


def fix_entities(root, name):
    """His mobs out, their spots posts (his undead counted as the living kinds); horses and fittings stay."""
    for e in root["entities"].v[1]:
        nbt = e.v["nbt"].v
        if nbt["id"].v in UNDEAD:
            nbt["id"] = P.Tag(P.STRING, UNDEAD[nbt["id"].v])
        elif nbt["id"].v == "minecraft:horse":
            for key in ("Attributes", "attributes", "ForgeCaps", "ForgeData", "forge:spawn_type"):
                nbt.pop(key, None)
    old_keep = P.KEEP
    P.KEEP = KEEP
    try:
        posts = P.fix_entities(root, name)
    finally:
        P.KEEP = old_keep
    # (bats and the like: gone with the mobs; the camp's elder guardian in the lab's tank too)
    return posts


def main(src):
    mod = os.path.join(src, "common", "src", "main", "resources", "data", "immersive_pillagers")
    out_struct = os.path.join(DATA, "structure", "illager_sites")
    all_posts = {}
    report = []
    for f in sorted(os.listdir(os.path.join(mod, "structure"))):
        his = f[:-4]
        ours = TEMPLATES[his]
        root = P.load(os.path.join(mod, "structure", f))
        chests = fix_blocks(root, ours)
        posts = fix_entities(root, ours)
        P.save(os.path.join(out_struct, ours + ".nbt"), root)
        if ours in NAMES.values():
            all_posts[ours] = posts
        report.append("%s -> %s: %d posts, %d containers" % (his, ours, len(posts), chests))
    for his, ours in NAMES.items():
        st = json.load(open(os.path.join(mod, "worldgen", "structure", his + ".json")))
        st.pop("spawn_overrides", None)
        st["spawn_overrides"] = {}
        st["biomes"] = "#%s:illager_sites/%s" % (NS, ours)
        st["start_pool"] = "%s:illager_sites/%s" % (NS, ours)
        P.write_json(os.path.join(DATA, "worldgen", "structure", "illager_sites", ours + ".json"), st)
        pool = json.load(open(os.path.join(mod, "worldgen", "template_pool", his, "start.json")))
        pool["name"] = "%s:illager_sites/%s" % (NS, ours)
        pool["elements"] = [{"element": {"element_type": "minecraft:single_pool_element", "processors": "minecraft:empty",
                                         "projection": e["element"].get("projection", "rigid"),
                                         "location": "%s:illager_sites/%s" % (NS, TEMPLATES[e["element"]["location"].split(":")[1]])},
                             "weight": e["weight"]} for e in pool["elements"]]
        P.write_json(os.path.join(DATA, "worldgen", "template_pool", "illager_sites", ours + ".json"), pool)
        ss = json.load(open(os.path.join(mod, "worldgen", "structure_set", his + ".json")))
        ss["structures"] = [{"structure": "%s:illager_sites/%s" % (NS, ours), "weight": 1}]
        ss["placement"]["salt"] = ss["placement"]["salt"] + SALT_SHIFT
        P.write_json(os.path.join(DATA, "worldgen", "structure_set", "illager_sites", ours + ".json"), ss)
        biomes = json.load(open(os.path.join(mod, "tags", "worldgen", "biome", "has_structure", his + ".json")))
        P.write_json(os.path.join(DATA, "tags", "worldgen", "biome", "illager_sites", ours + ".json"), {"values": biomes["values"]})
    tag_path = os.path.join(DATA, "tags", "worldgen", "structure", "illager_sites.json")
    tag = json.load(open(tag_path))
    tag["values"] = sorted(set(tag["values"]) | {"%s:illager_sites/%s" % (NS, n) for n in NAMES.values()})
    P.write_json(tag_path, tag)
    write_java(all_posts)
    print("\n".join(report))


def write_java(all_posts):
    lines = [
        "package com.jaymoskingdoms;",
        "",
        "import java.util.Map;",
        "",
        "/**",
        " * Generated by {@code tools/immersive_pillagers_sites.py}: don't edit by hand. Where Immersive Pillagers' own mobs stood",
        " * in each of its places (GNU GPL v3, by Conczin; his undead illagers counted as the living kinds), as {@link SitePosts}",
        " * has them: {@code R} a pillager, {@code M} a vindicator, {@code C} an evoker, {@code W} a villager at work, {@code P}",
        " * someone penned in. {@link IllagerSites} settles its dwellers there.",
        " */",
        "final class RaiderSitePosts {",
        "\tprivate RaiderSitePosts() {",
        "\t}",
        "",
        "\t/** Structure path (under {@code illager_sites/}) → its template's posts. */",
        "\tstatic final Map<String, SitePosts.Post[]> POSTS = Map.ofEntries(",
    ]
    entries = []
    for name in sorted(all_posts):
        posts = ", ".join("new SitePosts.Post(%d, %d, %d, '%s')" % p for p in all_posts[name])
        entries.append("\t\tMap.entry(\"%s\", new SitePosts.Post[] {%s})" % (name, posts))
    lines.append(",\n".join(entries))
    lines.append("\t);")
    lines.append("}")
    with open(JAVA, "w", newline="\n") as f:
        f.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    main(sys.argv[1])
