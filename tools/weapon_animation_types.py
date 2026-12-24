"""Gives every melee weapon in Powers, Kingdoms and Kitchen its Better Combat weapon type (the attack animations, reach
and hitbox it swings with), and checks that none is left without one.

    python -I tools/weapon_animation_types.py           # write the missing files
    python -I tools/weapon_animation_types.py --check   # exit 1 if a weapon has none

Better Combat reads data/<namespace>/weapon_attributes/<item>.json for the item <namespace>:<item>. A weapon with no
file swings with the plain vanilla arm and none of the pack's combos (Andy, 2026-12-03: "there is no animation on this
new bane blade, it should work like any sword, tag everything with their applicable animated weapon type").

TYPES maps each weapon to the file it inherits: one of our combos (jaymospowers:combo_*, tools/combat_animations.py) or a
Better Combat preset. A file that is already there is left as it is (its weapon was given its type on purpose).

Not given a type on purpose: tools that aren't weapons (pickaxes, shovels, hoes, the scalpel, the foraging knife), the
twin batons and the boxing gear (their own swings: armory/TwinBatons, boxing/Boxing), the leather whip and the Hunter's
flail (their own lash and jab: armory/Lash, and ToolSwingGateMixin hides a ball flail from Better Combat),
plain items carried as props (the Arcana staves, the hidden blade on the wrist) and the charged wands (one use each).

--check also reads every item in the pack's melee tags (minecraft:swords, axes, enchantable/melee_weapon and
sharp_weapon), so a weapon added later without a type fails it.

It also fails any weapon_attributes file whose trail_appearance has no "conditional" object: Better Combat reads the
file with Gson, which leaves a missing map null, and its client merges that map on every swing, so a sword with such a
parent crashes the game on its first swing (Andy, 2026-12-17, a click to skip a camp's film with an iron sword out).
"""
import glob
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MODS = {
    "jaymospowers": os.path.join(ROOT, "src", "main", "resources"),
    "jaymoskingdoms": os.path.join(ROOT, "kingdoms", "src", "main", "resources"),
    "jaymoskitchen": os.path.join(ROOT, "kitchen", "src", "main", "resources"),
}
P, K, KI = "jaymospowers:", "jaymoskingdoms:", "jaymoskitchen:"
SWORD, AXE, DAGGER, MACE = P + "combo_sword", P + "combo_axe", P + "combo_dagger", P + "combo_mace"
CLEAVER, CLAYMORE, SABER, STAFF = P + "combo_cleaver", P + "combo_claymore", P + "combo_saber", P + "combo_quarterstaff"
HAMMER, SICKLE, HATCHET = "bettercombat:hammer", "bettercombat:sickle", P + "combo_hatchet"
BC_SWORD, BC_AXE, BC_DAGGER = "bettercombat:sword", "bettercombat:axe", "bettercombat:dagger"

AETHER = ("skyroot", "holystone", "zanite", "gravitite", "arkenium")
ELEMENTS = ("water", "fire", "earth", "air", "lightning", "ice", "restoration", "death", "blood")

TYPES = {
    # Powers: the hunter's named blades and the war arms (armory/WarArms)
    P + "armour_piercing_blade": "bettercombat:rapier", P + "bleeding_blade": SWORD, P + "bane_blade": SWORD, P + "freezing_blade": SWORD,
    P + "venom_club": MACE, P + "bone_saw": CLEAVER,
    # the king's arms (armory/KingWeapons) and the alchemical forge's (armory/AlchemicalForge)
    P + "gutting_hook": SICKLE, P + "warchief_cleaver": CLEAVER, P + "ogre_kings_maul": HAMMER,
    P + "toxin_blade": SWORD, P + "injecting_scalpel": DAGGER,
    # the Aether's gear (aether/gear/AetherGear): shortswords, hammers and axes
    **{P + t + "_shortsword": SWORD for t in AETHER},
    **{P + t + "_hammer": HAMMER for t in AETHER},
    **{P + t + "_axe": AXE for t in AETHER},
    # the alchemist's ichorium (alchemy/gear/AlchemyGear)
    P + "ichorium_sword": SWORD, P + "ichorium_axe": AXE,
    # the powers' weapons: the Z Fighter's, Darktide's, the web's living blade, the Arsenal's relics and glass gauntlet
    P + "telescoping_staff": STAFF, P + "titanforged_greatsword": CLAYMORE, P + "heros_blade": SWORD,
    P + "tide_blade": SWORD, P + "living_blade": SWORD,
    P + "soul_saber": SABER, P + "voidreaver": SWORD, P + "echo_cleaver": CLEAVER, P + "tidebreaker": MACE,
    P + "sunfang": SWORD, P + "glass_gauntlet": "bettercombat:claw",
    # the swords in the stones (power/arsenal/SwordStone)
    **{P + s: SWORD for s in ("durandal", "laevateinn", "caladbolg", "gram", "hrunting")},
    # Soulslike Weaponry's moonstone axe (soulslike/Soulslike)
    P + "moonstone_axe": AXE,
    # its moonlight swords (soulslike/SoulsArms)
    P + "bluemoon_shortsword": SWORD, P + "lunar_shortsword": SWORD,
    **{P + s: CLAYMORE for s in ("bluemoon_greatsword", "lunar_greatsword", "pure_moonlight_greatsword")},
    # (the bosses' Soulslike weapons: soulslike/BossArms)
    P + "ruinblade": CLAYMORE, P + "daybringer": SWORD, P + "empowered_daybringer": CLAYMORE,
    P + "soul_reaper": "bettercombat:scythe", P + "forlorn_scythe": "bettercombat:scythe", P + "nightfall": HAMMER,
    P + "withered_whimstaff": STAFF, P + "draugr": SWORD,
    P + "bloodletter": SWORD, P + "wraithbane": AXE, P + "glimmerfang": SWORD, P + "hallowed_moon_sword": SWORD,
    P + "hallowed_moon_greatsword": CLAYMORE, P + "sealing_sword": AXE, P + "heap_of_raw_iron": CLAYMORE,
    P + "chapel_hammer": HAMMER, P + "silver_sword": SWORD, P + "beastwardens_blade": CLAYMORE, P + "furyblade": AXE,
    P + "duskedge": CLAYMORE, P + "mistveil": "bettercombat:katana", P + "excalibur": SWORD,
    P + "translucent_sword": SWORD, P + "translucent_glaive": "bettercombat:glaive", P + "translucent_double_greatsword": "bettercombat:twin_blade",
    P + "hellforge_blade": SWORD, P + "dragonbane": "bettercombat:katana", P + "featherlight": CLAYMORE, P + "skofnung": "bettercombat:coral_blade",
    P + "razor_of_ruin": DAGGER, P + "spinning_bonesaw": SWORD, P + "bloodlust": "bettercombat:katana", P + "sword_of_the_nightlord": CLAYMORE,
    # Kingdoms and Kitchen load without Powers, so theirs take Better Combat's own presets, never our combos.
    # Kingdoms: red iron, the From the Shadows blades, the silver sword, the labyrinth's and the glowwood's, the frost
    # anchor, Nightfall's cursed tusk
    K + "red_iron_sword": BC_SWORD, K + "red_iron_axe": BC_AXE,
    K + "devil_splitter": BC_SWORD, K + "thirst_for_blood": "bettercombat:claymore", K + "crystallized_dagger": BC_DAGGER,
    K + "silver_sword": BC_SWORD, K + "afterblow": BC_SWORD, K + "bloomreaver": BC_SWORD, K + "frost_anchor": "bettercombat:anchor",
    K + "cursed_tusk": BC_DAGGER,
    # the element staves and wands (ElementStaves), and the storm's last two staves, as the storm's first ones are
    **{K + f"{t}_{e}_{s}": "bettercombat:" + s for t in ("wooden", "iron", "steel", "netherite") for e in ELEMENTS
       for s in ("staff", "wand")},
    K + "staff_amber_lightning": "bettercombat:staff", K + "staff_stormbringer": "bettercombat:staff",
    # Kitchen: the knives (delight/Delight) and the foraging knife (forage/Forage)
    **{KI + m + "_knife": BC_DAGGER for m in ("flint", "copper", "iron", "golden", "diamond", "netherite", "foraging")},
}

MELEE_TAGS = ("swords.json", "axes.json", os.path.join("enchantable", "melee_weapon.json"),
              os.path.join("enchantable", "sharp_weapon.json"))
# in a melee tag but swung by their own code, not Better Combat's (see the notes above)
OWN_SWINGS = {P + "twin_batons", P + "leather_whip", P + "hunters_flail"}


# in Tinkers' melee tags for their modifiers, but shot, cast or struck, not swung
TINKERS_RANGED = {"tconstruct:longbow", "tconstruct:crossbow", "tconstruct:fishing_rod", "tconstruct:flint_and_brick"}


def attributes_path(item):
    ns, path = item.split(":")
    return os.path.join(MODS[ns], "data", ns, "weapon_attributes", path + ".json")


def has_type(item):
    """Whether Better Combat has a file for the item in any of our three mods' data (an item may be typed from another)."""
    ns, path = item.split(":")
    return any(os.path.exists(os.path.join(res, "data", ns, "weapon_attributes", path + ".json")) for res in MODS.values())


def registered(item):
    """Whether the item has an item definition (every registered item of ours has one)."""
    ns, path = item.split(":")
    return os.path.exists(os.path.join(MODS[ns], "assets", ns, "items", path + ".json"))


def bad_trails():
    """weapon_attributes files whose trail_appearance lacks the "conditional" object Better Combat needs (see above)."""
    bad = []
    for res in MODS.values():
        for path in sorted(glob.glob(os.path.join(res, "data", "*", "weapon_attributes", "**", "*.json"), recursive=True)):
            with open(path, encoding="utf-8") as fh:
                data = json.load(fh)
            trail = (data.get("attributes") or {}).get("trail_appearance")
            if trail is not None and not isinstance(trail.get("conditional"), dict):
                bad.append(os.path.relpath(path, ROOT))
    return bad


def tinkers_melee():
    """Jaymo's Tinkering's weapons, whose types Powers gives them (Powers has Better Combat, Tinkers' doesn't know it)."""
    tags = os.path.join(ROOT, "tinkering", "src", "main", "generated", "data", "tconstruct", "tags", "item", "modifiable", "melee")
    found = set()
    for tag in ("weapon", "primary", "sword", "parry"):
        with open(os.path.join(tags, tag + ".json"), encoding="utf-8") as fh:
            found.update(v if isinstance(v, str) else v["id"] for v in json.load(fh)["values"])
    return {item for item in found if not item.startswith("#")} - TINKERS_RANGED


def tagged_melee():
    found = set()
    for res in MODS.values():
        for tag in MELEE_TAGS:
            for f in glob.glob(os.path.join(res, "data", "*", "tags", "item", tag)):
                with open(f, encoding="utf-8") as fh:
                    for value in json.load(fh).get("values", []):
                        value = value if isinstance(value, str) else value.get("id", "")
                        if value.split(":")[0] in MODS:
                            found.add(value)
    return found


def main():
    check = "--check" in sys.argv[1:]
    problems, written = [], 0
    for item, parent in sorted(TYPES.items()):
        if not registered(item):
            problems.append(f"{item}: in TYPES but has no item definition (renamed or removed?)")
            continue
        if has_type(item):
            continue
        if check:
            problems.append(f"{item}: no Better Combat type (run tools/weapon_animation_types.py)")
            continue
        path = attributes_path(item)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w", encoding="utf-8", newline="\n") as fh:
            json.dump({"parent": parent}, fh, indent=2)
            fh.write("\n")
        written += 1
    for item in sorted((tagged_melee() | tinkers_melee()) - OWN_SWINGS):
        if not has_type(item) and item not in TYPES:
            problems.append(f"{item}: a melee weapon (tagged) with no Better Combat type; add it to TYPES")
    for path in bad_trails():
        problems.append(f'{path}: trail_appearance needs a "conditional" object (even empty: {{}}) or swings crash')
    for p in problems:
        print(p)
    if not check:
        print(f"wrote {written} weapon type file(s)")
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
