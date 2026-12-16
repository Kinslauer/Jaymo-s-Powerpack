"""Soulslike Weaponry's places and bosses for Kingdoms (com.jaymoskingdoms.soulslike): the files that aren't code.

Marium's Soulslike Weaponry by MariumBacchus is CC0 (see kingdoms/src/main/resources/licenses/soulslike-weaponry/NOTICE).
From a checkout of its source (github.com/mariumbacchus/Soulslike-Weaponry, the 1.21.1 Fabric branch) this copies the
Decaying King's, the Withered Demon's, the Old Champion's, the Frenzied Shade's, the Returning Knight's, the Fallen Icon's (both his
skins, and the holy moonlight pillars and the Core Beam's light), the Rime Giant's (their Frost Giant), the Rime Spectre's, the Soulmass's, the Day Stalker's and
his Warmth's, the Night Prowler's and her darkness's, the Monarch of Chaos's, the Chaos Orb's, the shadow orb's, the moonlight and sunlight blades' and the Day Stalker's fire's models, the Remnant's, the Dark Sorcerer's, the Familiar Ghost's and the Forlorn's skins, animations, skins and sounds, the kingdom's three
blocks' textures, the cathedral's blocks' (the Old Moon Altar's model too), the Blackstone Pedestal's (its model too), the Lost Soul's, the Shard of Uncertainty's and the withered ground's and its plants', and the Decaying Kingdom's,
the Champion's Graves', the Cathedral of Resurrection's and the Corrupt Altar's structures (their blocks, bosses and chest tables renamed into
jaymoskingdoms:, each boss's saved data cut to what a placed mob needs). Then it writes the blockstates, models, item
definitions, spawn eggs (vanilla_egg.py), sound entries, structure json, tags and loot tables (the cathedral's chests as the
old mod's datagen made them). Rerunning gives the same files.

    python3 -I kingdoms/tools/gen_soulslike.py <Soulslike-Weaponry checkout>
"""
import json
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.join(HERE, "..", "..")
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(REPO, "tools"))
import vanilla_egg  # noqa: E402
from library_import import read_nbt, write_nbt, Tag  # noqa: E402

RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data")
NS = "jaymoskingdoms"
OLD = "soulsweapons"

BLOCKS = ("infused_blackstone", "cracked_infused_blackstone", "crimson_obsidian")
# (theirs, ours)
MOBS = (("accursed_lord", "decaying_king"), ("withered_demon", "withered_demon"), ("draugr_boss", "old_champion"),
        ("night_shade", "frenzied_shade"), ("returning_knight", "returning_knight"), ("day_stalker", "day_stalker"), ("warmth_entity", "warmth"),
        ("night_prowler", "night_prowler"), ("chaos_monarch", "chaos_monarch"), ("frost_giant", "rime_giant"), ("rime_spectre", "rime_spectre"),
        ("soulmass", "soulmass"))
# the Day Stalker's fire: (their model and animations, their skin, ours); no animations where there's none
FIRE = (("holy_moonlight_pillar", "flame_pillar", "flame_pillar"), ("molten_metal", "molten_metal", "molten_metal"),
        ("growing_fireball", "growing_fireball", "sun_fireball"), ("holy_moonlight_pillar", "blackflame_explosion_entity", "blackflame_explosion"),
        ("night_skull", "night_skull", "night_skull"), ("nights_edge", "nights_edge", "nights_edge"), ("chaos_orb", "chaos_orb_0", "chaos_orb"),
        ("holy_moonlight_pillar", "holy_moonlight_pillar", "moonlight_pillar"))
# men's bodies in the old mod's biped skins (their armour drawn in): (their skin, ours)
SKINS = (("remnant_merged", "remnant"), ("dark_sorcerer_merged", "dark_sorcerer"), ("soul_reaper_ghost", "soul_reaper_ghost"))
# skins laid over one another into one (the old mod drew its armour layers over the body): (their skins, bottom first; ours)
LAYERED = ((("dark_sorcerer", "forlorn_inner", "forlorn_outer"), "forlorn"),)
# the moonlight blades' models (the big and the upright wear the big blade's skin; none has animations): (theirs, its skin, ours)
MOONLIGHT = (("moonlight_projectile_big", "moonlight_projectile_big", "moonlight"),
             ("vertical_moonlight_projectile", "moonlight_projectile_big", "moonlight_wave"),
             ("moonlight_projectile", "moonlight_projectile", "moonlight_small"))
# the sunlight blades: (their model, their skin, ours)
SUNLIGHT = (("moonlight_projectile", "sunlight_projectile_small", "sunlight"), ("moonlight_projectile_big", "sunlight_projectile_big", "sunlight_big"),
            ("vertical_moonlight_projectile", "sunlight_projectile_big", "sunlight_wave"))
# the cathedral's blocks: (theirs, ours, their texture)
CATHEDRAL = (("moonstone_block", "moonstone_block"), ("soulfire_stain", "soulfire_stain"), ("verglas_ore_deepslate", "deepslate_verglas_ore"))
# the rest of their ores (dropping themselves till Powers brings moonstone and verglas): (theirs, ours)
ORES = (("moonstone_ore", "moonstone_ore"), ("moonstone_ore_deepslate", "deepslate_moonstone_ore"), ("verglas_ore", "verglas_ore"))
# their structures' names for things that are ours under other names (their bosses, the cathedral's blocks)
RENAMES = {"accursed_lord_boss": "decaying_king", "draugr_boss": "old_champion", "altar_block": "old_moon_altar", "soul_lamp": "soulfire_lamp",
           "verglas_ore_deepslate": "deepslate_verglas_ore", "chests/cathedral_loot": "chests/cathedral", "chests/cathedral_good_loot": "chests/cathedral_good"}
SOUNDS = (("decaying_king_idle", "decaying_king_idle"), ("decaying_king_hurt", "decaying_king_hurt"),
          ("decaying_king_death", "decaying_king_death"), ("dawnbreaker_sound", "dawnbreaker"), ("demon_idle", "withered_demon_idle"),
          ("demon_walk", "withered_demon_walk"), ("demon_damage", "withered_demon_hurt"), ("demon_death", "withered_demon_death"),
          ("sword_hit_shield", "sword_hit_shield"), ("posture_break", "posture_break"), ("spawn_undead", "nightfall_spawn"),
          ("moonlight_big", "moonlight_big"), ("moonlight_small", "moonlight_small"), ("night_shade_idle", "frenzied_shade_idle"), ("night_shade_damage", "frenzied_shade_hurt"),
          ("night_shade_death", "frenzied_shade_death"), ("death_screams", "returning_knight_idle"), ("knight_hit", "returning_knight_hurt"),
          ("knight_death", "returning_knight_death"), ("knight_swipe", "returning_knight_swipe"), ("shield", "returning_knight_unbreakable"),
          ("nightfall_bonk", "nightfall_bonk"), ("day_stalker_chaos_storm", "day_stalker_chaos_storm"),
          ("day_stalker_decimate", "day_stalker_decimate"), ("day_stalker_pull", "day_stalker_pull"), ("day_stalker_radiance", "day_stalker_radiance"),
          ("day_stalker_spin_normal", "day_stalker_spin"), ("day_stalker_spin_empowered", "day_stalker_spin_empowered"),
          ("day_stalker_windup", "day_stalker_windup"), ("hard_boss_death_long", "hard_boss_death_long"),
          ("hard_boss_death_short", "hard_boss_death_short"), ("hard_boss_spawn", "hard_boss_spawn"), ("night_prowler_scream", "night_prowler_scream"),
          ("overheat_charge", "overheat_charge"), ("warmth_buff", "warmth_buff"), ("warmth_die", "warmth_die"),
          ("scythe_swipe", "scythe_swipe"), ("night_skull_die1", "night_skull_die"), ("night_skull_die2", "night_skull_die_2"),
          ("partner_dies", "partner_dies"), ("darkness_rise", "darkness_rise"), ("trinity", "trinity"), ("engulf", "engulf"),
          ("crit_hit", "crit_hit"), ("knight_death_laugh", "knight_death_laugh"), ("blinding_light_explosion", "blinding_light_explosion"),
          ("knight_core_beam", "knight_core_beam"), ("knight_thrust_sword", "knight_thrust_sword"), ("knight_sword_smash", "knight_sword_smash"),
          ("knight_charge_sword", "knight_charge_sword"), ("moonveil_horizontal", "moonveil_horizontal"), ("soulmass_idle", "soulmass_idle"))
# sounds that are another's second take, played at random with it: (the second, the first)
TAKES = {"night_skull_die_2": "night_skull_die"}
# spawn eggs: (body, spots)
EGGS = {"decaying_king": ((58, 40, 40), (232, 96, 32)), "withered_demon": ((44, 30, 30), (176, 40, 36)),
        "old_champion": ((156, 156, 156), (117, 103, 63)), "frenzied_shade": ((6, 21, 46), (252, 239, 63)),
        "returning_knight": ((34, 89, 88), (100, 5, 102)), "remnant": ((98, 99, 99), (0, 255, 234)), "dark_sorcerer": ((0, 0, 0), (39, 64, 55)),
        "day_stalker": ((33, 33, 33), (255, 128, 0)), "warmth": ((219, 135, 0), (255, 247, 235)),
        "night_prowler": ((0x34, 0x53, 0x85), (0xff, 0x17, 0x7c)), "soul_reaper_ghost": ((0xcd, 0xb0, 0xd6), (0xc9, 0x6c, 0xe6)),
        "forlorn": ((0x4a, 0x27, 0x44), (0x57, 0x01, 0x08)), "chaos_monarch": ((0x42, 0x00, 0x5c), (0, 0, 0)),
        "fallen_icon": ((0xcb, 0xd1, 0xd0), (0x05, 0xf5, 0xb9)), "rime_giant": ((0x02, 0x52, 0x3f), (0x46, 0xdf, 0xfa)),
        "rime_spectre": ((0x6a, 0xe6, 0xfc), (0x06, 0x48, 0x54)), "evil_forlorn": ((0x57, 0x01, 0x08), (0x4a, 0x27, 0x44)),
        "soulmass": ((0x44, 0x93, 0xba), (0x93, 0x60, 0x88))}
# the king's saved data kept in the structure (the rest is the old mod's and the game's defaults)
KEEP = ("id", "Pos", "Rotation", "Motion", "PersistenceRequired")


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def copy(src, dst):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)


def art(theirs):
    a = os.path.join(theirs, "src", "main", "resources", "assets", OLD)
    for old, new in MOBS:
        copy(os.path.join(a, "geo", "entity", old + ".geo.json"), os.path.join(ASSETS, "geckolib", "models", "entity", new + ".geo.json"))
        copy(os.path.join(a, "animations", "entity", old + ".animation.json"),
             os.path.join(ASSETS, "geckolib", "animations", "entity", new + ".animation.json"))
        copy(os.path.join(a, "textures", "entity", old + ".png"), os.path.join(ASSETS, "textures", "entity", new + ".png"))
    # the Fallen Icon (their Moonknight) wears one skin, then the Harbinger of Moonlight's; his Core Beam has its own light
    copy(os.path.join(a, "geo", "entity", "moonknight.geo.json"), os.path.join(ASSETS, "geckolib", "models", "entity", "fallen_icon.geo.json"))
    copy(os.path.join(a, "animations", "entity", "moonknight.animation.json"),
         os.path.join(ASSETS, "geckolib", "animations", "entity", "fallen_icon.animation.json"))
    for phase, new in (("1", "fallen_icon"), ("2", "fallen_icon_phase_2")):
        copy(os.path.join(a, "textures", "entity", "moonknight", "moonknight_phase_%s.png" % phase), os.path.join(ASSETS, "textures", "entity", new + ".png"))
    copy(os.path.join(a, "textures", "entity", "core_beam.png"), os.path.join(ASSETS, "textures", "entity", "core_beam.png"))
    for old, new in SKINS:
        copy(os.path.join(a, "textures", "entity", old + ".png"), os.path.join(ASSETS, "textures", "entity", new + ".png"))
    from PIL import Image
    for olds, new in LAYERED:
        out = None
        for old in olds:
            with Image.open(os.path.join(a, "textures", "entity", old + ".png")) as im:
                layer = im.convert("RGBA")
            out = layer if out is None else Image.alpha_composite(out, layer)
        out.save(os.path.join(ASSETS, "textures", "entity", new + ".png"))
    copy(os.path.join(a, "geo", "cannonball.geo.json"), os.path.join(ASSETS, "geckolib", "models", "entity", "shadow_orb.geo.json"))
    copy(os.path.join(a, "textures", "entity", "shadow_orb.png"), os.path.join(ASSETS, "textures", "entity", "shadow_orb.png"))
    write(os.path.join(ASSETS, "geckolib", "animations", "entity", "shadow_orb.animation.json"), {"format_version": "1.8.0", "animations": {}})
    for old, skin, new in MOONLIGHT:
        copy(os.path.join(a, "geo", old + ".geo.json"), os.path.join(ASSETS, "geckolib", "models", "entity", new + ".geo.json"))
        copy(os.path.join(a, "textures", "entity", skin + ".png"), os.path.join(ASSETS, "textures", "entity", new + ".png"))
        write(os.path.join(ASSETS, "geckolib", "animations", "entity", new + ".animation.json"), {"format_version": "1.8.0", "animations": {}})
    for old, skin, new in SUNLIGHT:
        copy(os.path.join(a, "geo", old + ".geo.json"), os.path.join(ASSETS, "geckolib", "models", "entity", new + ".geo.json"))
        copy(os.path.join(a, "textures", "entity", skin + ".png"), os.path.join(ASSETS, "textures", "entity", new + ".png"))
        write(os.path.join(ASSETS, "geckolib", "animations", "entity", new + ".animation.json"), {"format_version": "1.8.0", "animations": {}})
    for old, skin, new in FIRE:
        copy(os.path.join(a, "geo", "entity", old + ".geo.json"), os.path.join(ASSETS, "geckolib", "models", "entity", new + ".geo.json"))
        anim = os.path.join(a, "animations", "entity", old + ".animation.json")
        if os.path.exists(anim):
            copy(anim, os.path.join(ASSETS, "geckolib", "animations", "entity", new + ".animation.json"))
        else:
            write(os.path.join(ASSETS, "geckolib", "animations", "entity", new + ".animation.json"), {"format_version": "1.8.0", "animations": {}})
        for ext in (".png", ".png.mcmeta"):
            if os.path.exists(os.path.join(a, "textures", "entity", skin + ext)):
                copy(os.path.join(a, "textures", "entity", skin + ext), os.path.join(ASSETS, "textures", "entity", new + ext))
    for old, new in SOUNDS:
        copy(os.path.join(a, "sounds", old + ".ogg"), os.path.join(ASSETS, "sounds", "soulslike", new + ".ogg"))
    for b in BLOCKS:
        for ext in (".png", ".png.mcmeta"):
            copy(os.path.join(a, "textures", "block", b + ext), os.path.join(ASSETS, "textures", "block", b + ext))
    for old, new in CATHEDRAL + ORES + (("soul_lamp", "soulfire_lamp"), ("soul_lamp_on", "soulfire_lamp_on"), ("altar_texture", "old_moon_altar"),
                     ("blackstone_pedestal", "blackstone_pedestal")):
        for ext in (".png", ".png.mcmeta"):
            if os.path.exists(os.path.join(a, "textures", "block", old + ext)):
                copy(os.path.join(a, "textures", "block", old + ext), os.path.join(ASSETS, "textures", "block", new + ext))
    for icon in ICONS:
        for ext in (".png", ".png.mcmeta"):
            copy(os.path.join(a, "textures", "item", icon + ext), os.path.join(ASSETS, "textures", "item", icon + ext))
    # those with more shades than the Reason look allows (docs/Vanilla-Style.md), cut down to it
    for path, shades in ((os.path.join(ASSETS, "textures", "block", "moonstone_block.png"), BLOCK_SHADES),
                         (os.path.join(ASSETS, "textures", "item", "lost_soul.png"), ICON_SHADES),
                         (os.path.join(ASSETS, "textures", "item", "chaos_orb.png"), ICON_SHADES),
                         (os.path.join(ASSETS, "textures", "item", "shard_of_uncertainty.png"), ICON_SHADES),
                         (os.path.join(ASSETS, "textures", "block", "blackstone_pedestal.png"), BLOCK_SHADES),
                         (os.path.join(ASSETS, "textures", "block", "moonstone_ore.png"), BLOCK_SHADES),
                         (os.path.join(ASSETS, "textures", "block", "deepslate_moonstone_ore.png"), BLOCK_SHADES)):
        few(path, shades)
    # the altar's model, its texture ours (Blockbench's own notes left out)
    with open(os.path.join(a, "models", "block", "altar_block.json"), encoding="utf-8") as f:
        altar = json.load(f)
    altar.pop("credit", None)
    altar.pop("groups", None)
    for e in altar["elements"]:
        e.pop("color", None)
    altar["textures"] = {"0": "%s:block/old_moon_altar" % NS, "particle": "%s:block/old_moon_altar" % NS}
    write(os.path.join(ASSETS, "models", "block", "old_moon_altar.json"), altar)
    # the Blackstone Pedestal's model the same way
    with open(os.path.join(a, "models", "block", "blackstone_pedestal.json"), encoding="utf-8") as f:
        pedestal = json.load(f)
    pedestal.pop("credit", None)
    pedestal.pop("groups", None)
    for e in pedestal["elements"]:
        e.pop("color", None)
    pedestal["textures"] = {"0": "%s:block/blackstone_pedestal" % NS, "particle": "%s:block/blackstone_pedestal" % NS}
    write(os.path.join(ASSETS, "models", "block", "blackstone_pedestal.json"), pedestal)


# the items drawn from their own icons
ICONS = ("lost_soul", "chaos_orb", "shard_of_uncertainty")
# the most shades a block face and an item icon keep (vanilla stays under 80 and 36)
BLOCK_SHADES = 64
ICON_SHADES = 32


def few(path, shades):
    """Cuts a picture down to `shades` colours (its see-through pixels kept), in place."""
    from PIL import Image
    with Image.open(path) as im:
        rgba = im.convert("RGBA")
    alpha = rgba.getchannel("A").point(lambda v: 255 if v >= 128 else 0)
    cut = rgba.convert("RGB").quantize(shades, method=Image.Quantize.MEDIANCUT).convert("RGBA")
    cut.putalpha(alpha)
    cut.save(path)


def blocks():
    for b in BLOCKS:
        write(os.path.join(ASSETS, "blockstates", b + ".json"), {"variants": {"": {"model": "%s:block/%s" % (NS, b)}}})
        write(os.path.join(ASSETS, "models", "block", b + ".json"), {"parent": "minecraft:block/cube_all", "textures": {"all": "%s:block/%s" % (NS, b)}})
        write(os.path.join(ASSETS, "items", b + ".json"), {"model": {"type": "minecraft:model", "model": "%s:block/%s" % (NS, b)}})
        write(os.path.join(DATA, NS, "loot_table", "blocks", b + ".json"), {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "%s:%s" % (NS, b)}],
                       "conditions": [{"condition": "minecraft:survives_explosion"}]}],
            "random_sequence": "%s:blocks/%s" % (NS, b)})
    cube = [new for _, new in CATHEDRAL + ORES]
    for b in cube:
        write(os.path.join(ASSETS, "blockstates", b + ".json"), {"variants": {"": {"model": "%s:block/%s" % (NS, b)}}})
        write(os.path.join(ASSETS, "models", "block", b + ".json"), {"parent": "minecraft:block/cube_all", "textures": {"all": "%s:block/%s" % (NS, b)}})
    write(os.path.join(ASSETS, "blockstates", "old_moon_altar.json"), {"variants": {
        "facing=%s" % d: dict({"model": "%s:block/old_moon_altar" % NS}, **({"y": y} if y else {}))
        for d, y in (("east", 270), ("north", 180), ("south", 0), ("west", 90))}})
    write(os.path.join(ASSETS, "blockstates", "soulfire_lamp.json"), {"variants": {
        "lit=false": {"model": "%s:block/soulfire_lamp" % NS}, "lit=true": {"model": "%s:block/soulfire_lamp_on" % NS}}})
    for m in ("soulfire_lamp", "soulfire_lamp_on"):
        write(os.path.join(ASSETS, "models", "block", m + ".json"), {"parent": "minecraft:block/cube_all", "textures": {"all": "%s:block/%s" % (NS, m)}})
    write(os.path.join(ASSETS, "blockstates", "blackstone_pedestal.json"), {"variants": {"": {"model": "%s:block/blackstone_pedestal" % NS}}})
    for b in cube + ["old_moon_altar", "soulfire_lamp", "blackstone_pedestal"]:
        write(os.path.join(ASSETS, "items", b + ".json"), {"model": {"type": "minecraft:model", "model": "%s:block/%s" % (NS, b)}})
        write(os.path.join(DATA, NS, "loot_table", "blocks", b + ".json"), {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "%s:%s" % (NS, b)}],
                       "conditions": [{"condition": "minecraft:survives_explosion"}]}],
            "random_sequence": "%s:blocks/%s" % (NS, b)})
    for icon in ICONS:
        write(os.path.join(ASSETS, "items", icon + ".json"), {"model": {"type": "minecraft:model", "model": "%s:item/%s" % (NS, icon)}})
        write(os.path.join(ASSETS, "models", "item", icon + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "%s:item/%s" % (NS, icon)}})
    ores = [new for _, new in ORES]
    mined = list(BLOCKS) + ["old_moon_altar", "moonstone_block", "soulfire_stain", "deepslate_verglas_ore", "blackstone_pedestal"] + ores
    for name, values in (("mineable/pickaxe", mined), ("needs_diamond_tool", ["crimson_obsidian", "old_moon_altar", "blackstone_pedestal"]),
                         ("needs_iron_tool", ["deepslate_verglas_ore"] + ores)):
        tag(os.path.join(DATA, "minecraft", "tags", "block", name + ".json"), ["%s:%s" % (NS, v) for v in values])
    # what the altar takes: a Lost Soul calls the Returning Knight; the Old Champion's call (the Draugr) comes with Powers
    write(os.path.join(DATA, NS, "tags", "item", "summons", "returning_knight.json"), {"values": ["%s:lost_soul" % NS]})
    write(os.path.join(DATA, NS, "tags", "item", "summons", "old_champion.json"), {"values": []})
    # what the pedestal takes: the Wither's Shard of Uncertainty calls the Monarch of Chaos; the Decaying King's (the demon heart)
    # comes with Powers
    write(os.path.join(DATA, NS, "tags", "item", "summons", "chaos_monarch.json"), {"values": ["%s:shard_of_uncertainty" % NS]})
    write(os.path.join(DATA, NS, "tags", "item", "summons", "decaying_king.json"), {"values": []})
    # the altar's call for the Fallen Icon (the old mod's Essence of Eventide) comes with Powers too
    write(os.path.join(DATA, NS, "tags", "item", "summons", "fallen_icon.json"), {"values": []})
    loot()
    drops()


# bosses whose drops are all Powers' (weapons, Sovereign Souls, essences): each drops one of everything in
# #jaymoskingdoms:boss_drops/<boss>, which Powers fills (Powers' data/jaymoskingdoms/tags/item/boss_drops/; the old mod's
# BOSS_DROPS: the Fallen Icon's Lunar Greatsword, white Sovereign Soul, Essence of Luminescence and Moonstone, and so on)
DROPS = ("fallen_icon", "decaying_king", "chaos_monarch", "day_stalker", "old_champion", "night_prowler", "returning_knight",
         "frenzied_shade")
# (a Frenzied Shade's four copies drop none of it: FrenziedShade.shouldDropLoot)


def drops():
    for boss in DROPS:
        write(os.path.join(DATA, NS, "tags", "item", "boss_drops", boss + ".json"), {"values": []})
        pool = {"rolls": 1, "entries": [{"type": "minecraft:tag", "items": "#%s:boss_drops/%s" % (NS, boss), "expand": False}]}
        write(os.path.join(DATA, NS, "loot_table", "entities", boss + ".json"), {
            "type": "minecraft:entity", "pools": [pool], "random_sequence": "%s:entities/%s" % (NS, boss)})
    # monsters that drop a Powers thing now and then when a player kills them (0 or 1, one more a level of looting), as
    # the old mod's datagen had it: what in #jaymoskingdoms:mob_drops/<monster> (the Remnant's soul ingot, the Withered
    # Demon's heart)
    for mob in MOB_CHANCE:
        write(os.path.join(DATA, NS, "tags", "item", "mob_drops", mob + ".json"), {"values": []})
        write(os.path.join(DATA, NS, "loot_table", "entities", mob + ".json"), {
            "type": "minecraft:entity",
            "pools": [{"rolls": 1, "bonus_rolls": 0, "conditions": [{"condition": "minecraft:killed_by_player"}],
                       "entries": [{"type": "minecraft:tag", "items": "#%s:mob_drops/%s" % (NS, mob), "expand": False, "functions": [
                           {"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 0, "max": 1}},
                           {"function": "minecraft:enchanted_count_increase", "enchantment": "minecraft:looting",
                            "count": {"type": "minecraft:uniform", "min": 0, "max": 1}}]}]}],
            "random_sequence": "%s:entities/%s" % (NS, mob)})
    # the moonstone and verglas ores drop Powers' moonstone and verglas (fortune adds more); with Silk Touch, themselves
    for ore, metal in ORE_METALS.items():
        write(os.path.join(DATA, NS, "loot_table", "blocks", ore + ".json"), {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "bonus_rolls": 0, "entries": [{"type": "minecraft:alternatives", "children": [
                # 26.3's shape, as vanilla's diamond_ore: "condition" names the silk-touch predicate, "modifier" the functions
                {"type": "minecraft:item", "name": "%s:%s" % (NS, ore), "condition": "minecraft:tool/can_silk_touch"},
                {"type": "minecraft:item", "name": metal, "modifier": [
                    {"type": "minecraft:apply_bonus", "enchantment": "minecraft:fortune", "formula": "minecraft:ore_drops"},
                    {"type": "minecraft:explosion_decay"}]}]}]}],
            "random_sequence": "%s:blocks/%s" % (NS, ore)})
    # monsters' drops as the old mod's datagen made them, what's Powers' (the Rime Giant's soul ingots) in
    # #jaymoskingdoms:mob_drops/<monster>, empty until Powers fills it
    for mob, pools in MOB_LOOT.items():
        powers = []
        if mob in MOB_POWERS:
            write(os.path.join(DATA, NS, "tags", "item", "mob_drops", mob + ".json"), {"values": []})
            powers = [{"rolls": {"type": "minecraft:uniform", "min": 1, "max": 3}, "bonus_rolls": 0,
                       "entries": [{"type": "minecraft:tag", "items": "#%s:mob_drops/%s" % (NS, mob), "expand": False}]}]
        write(os.path.join(DATA, NS, "loot_table", "entities", mob + ".json"), {
            "type": "minecraft:entity",
            "pools": powers + [{"rolls": {"type": "minecraft:uniform", "min": least, "max": most}, "bonus_rolls": 0,
                                "entries": [{"type": "minecraft:item", "name": item}]} for item, least, most in pools],
            "random_sequence": "%s:entities/%s" % (NS, mob)})
    # the Soulmass: two to five Lost Souls (and one more a level of looting) when a player kills it
    write(os.path.join(DATA, NS, "loot_table", "entities", "soulmass.json"), {
        "type": "minecraft:entity",
        "pools": [{"rolls": 1, "bonus_rolls": 0, "condition": {"type": "minecraft:killed_by_player"},
                   "entries": [{"type": "minecraft:item", "name": "%s:lost_soul" % NS, "modifier": [
                       {"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 2, "max": 5}},
                       {"type": "minecraft:enchanted_count_increase", "enchantment": "minecraft:looting",
                        "count": {"type": "minecraft:uniform", "min": 0, "max": 1}}]}]}],
        "random_sequence": "%s:entities/soulmass" % NS})


# monsters' own drops (item, least, most rolls), and the monsters with Powers' drops too (the Rime Giant's 1 to 3 soul ingots)
MOB_LOOT = {"rime_giant": [("minecraft:ice", 1, 4)], "rime_spectre": [("minecraft:blue_ice", 1, 4)]}
MOB_POWERS = ("rime_giant",)
# monsters with a Powers drop now and then (see drops())
MOB_CHANCE = ("remnant", "withered_demon")
# the ores and the Powers metal each drops
ORE_METALS = {"moonstone_ore": "jaymospowers:moonstone", "deepslate_moonstone_ore": "jaymospowers:moonstone",
              "verglas_ore": "jaymospowers:verglas", "deepslate_verglas_ore": "jaymospowers:verglas"}


def entry(name, weight, least=None, most=None, enchant=False):
    e = {"type": "minecraft:item", "name": name, "weight": weight}
    if least is not None:
        e["functions"] = [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": least, "max": most}}]
    if enchant:
        e["functions"] = [{"function": "minecraft:enchant_randomly"}]
    return e


def pool(least, most, entries):
    rolls = least if least == most else {"type": "minecraft:uniform", "min": least, "max": most}
    return {"rolls": rolls, "bonus_rolls": 0, "entries": entries}


def loot():
    """The cathedral's two chest tables, as the old mod's datagen made them (its Chungus Emerald left out)."""
    soul = "%s:lost_soul" % NS
    good = pool(2, 5, [entry("minecraft:diamond", 4, 1, 3), entry("minecraft:iron_ingot", 15, 1, 5), entry("minecraft:iron_nugget", 25, 1, 5),
                       entry("minecraft:gold_ingot", 15, 2, 7), entry(soul, 15, 1, 3), entry("minecraft:bone", 25, 4, 6),
                       entry("minecraft:chainmail_helmet", 15), entry("minecraft:chainmail_chestplate", 10),
                       entry("minecraft:chainmail_leggings", 10), entry("minecraft:chainmail_boots", 15), entry("minecraft:book", 20, enchant=True),
                       entry("minecraft:golden_apple", 15), entry("minecraft:enchanted_golden_apple", 2)])
    plain = [pool(1, 3, [entry("minecraft:golden_apple", 15), entry("minecraft:enchanted_golden_apple", 1), entry("minecraft:music_disc_stal", 10),
                         entry("minecraft:name_tag", 20), entry("minecraft:iron_chestplate", 10), entry("minecraft:iron_helmet", 15),
                         entry("minecraft:iron_leggings", 5), entry("minecraft:iron_boots", 5), entry("minecraft:book", 10, enchant=True)]),
             pool(1, 4, [entry("minecraft:iron_ingot", 10, 1, 4), entry("minecraft:gold_ingot", 5, 1, 4), entry("minecraft:deepslate_tiles", 20),
                         entry(soul, 20, 1, 4), entry("minecraft:coal", 15, 1, 4), entry("minecraft:iron_block", 4, 1, 2)]),
             pool(3, 3, [entry("minecraft:bone", 10, 1, 8), entry("minecraft:iron_nugget", 15, 1, 7), entry("minecraft:string", 10, 1, 8)])]
    for name, pools in (("cathedral_good", [good]), ("cathedral", plain)):
        write(os.path.join(DATA, NS, "loot_table", "chests", name + ".json"),
              {"type": "minecraft:chest", "pools": pools, "random_sequence": "%s:chests/%s" % (NS, name)})


def tag(path, add):
    """Puts `add` into a tag file (each kept if it's there already), leaving the file's own layout as it is."""
    if not os.path.exists(path):
        write(path, {"values": list(add)})
        return
    with open(path, encoding="utf-8") as f:
        text = f.read()
    have = json.loads(text)["values"]
    for v in add:
        if v in have:
            continue
        end = text.rindex("]")
        last = text.rindex('"', 0, end) + 1
        line = text.rfind("\n", 0, last) + 1
        indent = text[line:len(text[:line]) + len(text[line:]) - len(text[line:].lstrip())]
        text = text[:last] + ",\n" + indent + json.dumps(v) + text[last:]
        have.append(v)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def eggs():
    for name, (base, spots) in EGGS.items():
        vanilla_egg.save(os.path.join(ASSETS, "textures", "item", name + "_spawn_egg.png"), base, spots)
        write(os.path.join(ASSETS, "items", name + "_spawn_egg.json"), {"model": {"type": "minecraft:model", "model": "%s:item/%s_spawn_egg" % (NS, name)}})
        write(os.path.join(ASSETS, "models", "item", name + "_spawn_egg.json"),
              {"parent": "minecraft:item/generated", "textures": {"layer0": "%s:item/%s_spawn_egg" % (NS, name)}})


def sounds():
    path = os.path.join(ASSETS, "sounds.json")
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    for _, new in SOUNDS:
        if new in TAKES:
            continue
        takes = [new] + [k for k, v in TAKES.items() if v == new]
        data[new] = {"subtitle": "subtitles.%s.%s" % (NS, new), "sounds": ["%s:soulslike/%s" % (NS, t) for t in takes]}
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(data, indent="\t", ensure_ascii=False) + "\n")


def rename(tag):
    """Every soulsweapons: name in a structure, ours (the old bosses' ids are our bosses')."""
    if tag.kind == 8 and tag.value.startswith(OLD + ":"):
        name = tag.value[len(OLD) + 1:]
        tag.value = NS + ":" + RENAMES.get(name, name)
    elif tag.kind == 10:
        for v in tag.value.values():
            rename(v)
    elif tag.kind == 9:
        for v in tag.value[1]:
            rename(v)


def template(theirs, old, ours):
    """Copies their structure `old` to ours, `ours`, each placed mob's saved data cut to KEEP."""
    src = os.path.join(theirs, "src", "main", "resources", "data", OLD, "structure", old + ".nbt")
    with open(src, "rb") as f:
        root = read_nbt(f.read())
    for e in root.value["entities"].value[1]:
        nbt = e.value["nbt"].value
        for k in list(nbt):
            if k not in KEEP:
                del nbt[k]
        nbt["PersistenceRequired"] = Tag(1, 1)
    rename(root)
    out = os.path.join(DATA, NS, "structure", ours + ".nbt")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "wb") as f:
        f.write(write_nbt(root))


def place(name, biomes, adapt, height, salt, project=None, overrides=None):
    """The worldgen of a one-piece structure `name`: its piece is structure/`name`/PIECES[`name`].nbt."""
    wg = os.path.join(DATA, NS, "worldgen")
    s = {"type": "minecraft:jigsaw", "biomes": "#%s:has_structure/%s" % (NS, name), "step": "surface_structures",
         "terrain_adaptation": adapt, "spawn_overrides": overrides or {}, "start_pool": "%s:%s" % (NS, name), "size": 1,
         "start_height": {"absolute": height}}
    if project:
        s["project_start_to_heightmap"] = project
    s.update({"max_distance_from_center": 80, "use_expansion_hack": False})
    write(os.path.join(wg, "structure", name + ".json"), s)
    write(os.path.join(wg, "template_pool", name + ".json"), {
        "name": "%s:%s" % (NS, name), "fallback": "minecraft:empty",
        "elements": [{"element": {"element_type": "minecraft:single_pool_element", "processors": "minecraft:empty", "projection": "rigid",
                                  "location": "%s:%s/%s" % (NS, name, PIECES[name])}, "weight": 1}]})
    write(os.path.join(wg, "structure_set", SETS[name] + ".json"), {
        "structures": [{"structure": "%s:%s" % (NS, name), "weight": 1}],
        "placement": {"type": "minecraft:random_spread", "spacing": 60, "separation": 30, "salt": salt}})
    write(os.path.join(DATA, NS, "tags", "worldgen", "biome", "has_structure", name + ".json"), {"values": biomes if isinstance(biomes, list) else [biomes]})


PIECES = {"decaying_kingdom": "hall", "champions_graves": "main", "cathedral_of_resurrection": "main", "corrupt_altar": "main"}
SETS = {"decaying_kingdom": "decaying_kingdoms", "champions_graves": "champions_graves", "cathedral_of_resurrection": "cathedrals_of_resurrection",
        "corrupt_altar": "corrupt_altars"}


def structure(theirs):
    template(theirs, "decaying_kingdom_altarnate", "decaying_kingdom/hall")
    place("decaying_kingdom", "#minecraft:is_nether", "beard_thin", 33, 92177219)
    template(theirs, "champions_graves_main", "champions_graves/main")
    place("champions_graves", "#minecraft:is_taiga", "bury", 0, 61482203, "WORLD_SURFACE_WG")
    template(theirs, "cathedral_of_resurrection", "cathedral_of_resurrection/main")
    # dark sorcerers haunt the whole cathedral, one to four at a time
    place("cathedral_of_resurrection", "#minecraft:is_hill", "beard_thin", 0, 73915561, "WORLD_SURFACE_WG", {"monster": {
        "bounding_box": "full", "spawns": [{"type": "%s:dark_sorcerer" % NS, "weight": 100,
                                            "count": {"type": "minecraft:uniform", "min_inclusive": 1, "max_inclusive": 4}}]}})
    # (the old mod built the Corrupt Altar but never placed it in a structure set; here it has its own, on the plains and savannas)
    template(theirs, "corrupt_altar_main_altarnate", "corrupt_altar/main")
    place("corrupt_altar", ["minecraft:plains", "minecraft:savanna"], "beard_thin", 0, 38264917, "WORLD_SURFACE_WG")
    ores()


# their ore veins: (ours, stone's ore, deepslate's ore, vein size, veins a chunk, lowest, highest), as the old mod's datagen made them
VEINS = (("moonstone_ore", "moonstone_ore", "deepslate_moonstone_ore", 5, 4, -80, 16),
         ("verglas_ore", "verglas_ore", "deepslate_verglas_ore", 3, 50, -80, 300))


def ores():
    wg = os.path.join(DATA, NS, "worldgen")
    for name, stone, deep, size, count, low, high in VEINS:
        write(os.path.join(wg, "feature", name + ".json"), {
            "type": "minecraft:ore", "discard_chance_on_air_exposure": 0.75, "size": size,
            "targets": [{"state": "%s:%s" % (NS, stone), "target": {"predicate_type": "minecraft:tag_match", "tag": "minecraft:stone_ore_replaceables"}},
                        {"state": "%s:%s" % (NS, deep), "target": {"predicate_type": "minecraft:tag_match",
                                                                     "tag": "minecraft:deepslate_ore_replaceables"}}]})
        write(os.path.join(wg, "placed_feature", name + ".json"), {
            "feature": "%s:%s" % (NS, name),
            "placement": [{"type": "minecraft:count", "count": count}, {"type": "minecraft:in_square"},
                          {"type": "minecraft:height_range", "height": {"type": "minecraft:trapezoid", "min_inclusive": {"absolute": low},
                                                                        "max_inclusive": {"absolute": high}}},
                          {"type": "minecraft:biome"}]})


def tags():
    bosses = ["%s:%s" % (NS, b) for b in ("decaying_king", "old_champion", "frenzied_shade", "returning_knight", "day_stalker",
                                              "night_prowler", "chaos_monarch", "fallen_icon")]
    tag(os.path.join(DATA, "c", "tags", "entity_type", "bosses.json"), bosses)
    tag(os.path.join(DATA, NS, "tags", "entity_type", "boss_intro.json"), bosses)
    tag(os.path.join(DATA, "minecraft", "tags", "entity_type", "inverted_healing_and_harm.json"),
        ["%s:%s" % (NS, m) for m in ("decaying_king", "withered_demon", "old_champion", "frenzied_shade", "returning_knight", "remnant",
                                     "dark_sorcerer", "soul_reaper_ghost", "forlorn", "rime_giant", "evil_forlorn",
                                     "soulmass")])
    tag(os.path.join(DATA, "minecraft", "tags", "entity_type", "freeze_immune_entity_types.json"),
        ["%s:%s" % (NS, m) for m in ("rime_giant", "rime_spectre")])


# the withered ground the Monarch of Chaos leaves: its ages' (0 and 1 look the same) textures, plants (theirs is ours) and tall plants
WITHERED_GROUND = ("withered_dirt", "withered_grass_block")
WITHERED_PLANTS = ("withered_grass", "withered_fern", "withered_berry_bush", "hydrangea")
WITHERED_TALL = ("withered_tall_grass", "withered_large_fern", "oleander")
# their age textures' endings, by age
AGES = ("", "", "_1", "_2")


def withered(theirs):
    a = os.path.join(theirs, "src", "main", "resources", "assets", OLD, "textures", "block")
    pics = ["withered_dirt" + e for e in ("", "_1", "_2", "_3")] + ["withered_grass_block" + e for e in ("", "_1", "_2", "_3")]
    pics += ["withered_grass_block_side" + e for e in ("", "_1", "_2", "_3")] + list(WITHERED_PLANTS)
    pics += [t + h for t in WITHERED_TALL for h in ("_bottom", "_top")]
    for pic in pics:
        out = os.path.join(ASSETS, "textures", "block", pic + ".png")
        copy(os.path.join(a, pic + ".png"), out)
        few(out, BLOCK_SHADES)
    block = "%s:block/" % NS
    for age in range(3):
        end = AGES[age + 1] if age else ""
        write(os.path.join(ASSETS, "models", "block", "withered_dirt_%d.json" % age),
              {"parent": "minecraft:block/cube_all", "textures": {"all": block + "withered_dirt" + end}})
        write(os.path.join(ASSETS, "models", "block", "withered_grass_block_%d.json" % age),
              {"parent": "minecraft:block/cube_bottom_top", "textures": {"top": block + "withered_grass_block" + end,
                                                                         "bottom": block + "withered_dirt" + end,
                                                                         "side": block + "withered_grass_block_side" + end}})
    for g in WITHERED_GROUND:
        write(os.path.join(ASSETS, "blockstates", g + ".json"),
              {"variants": {"age=%d" % age: {"model": block + "%s_%d" % (g, max(0, age - 1))} for age in range(4)}})
        write(os.path.join(ASSETS, "items", g + ".json"), {"model": {"type": "minecraft:model", "model": block + g + "_0"}})
    for p in WITHERED_PLANTS:
        write(os.path.join(ASSETS, "models", "block", p + ".json"), {"parent": "minecraft:block/cross", "textures": {"cross": block + p}})
        write(os.path.join(ASSETS, "blockstates", p + ".json"), {"variants": {"": {"model": block + p}}})
        write(os.path.join(ASSETS, "models", "item", p + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": block + p}})
        write(os.path.join(ASSETS, "items", p + ".json"), {"model": {"type": "minecraft:model", "model": "%s:item/%s" % (NS, p)}})
    for t in WITHERED_TALL:
        for h in ("bottom", "top"):
            write(os.path.join(ASSETS, "models", "block", "%s_%s.json" % (t, h)),
                  {"parent": "minecraft:block/cross", "textures": {"cross": block + "%s_%s" % (t, h)}})
        write(os.path.join(ASSETS, "blockstates", t + ".json"), {"variants": {
            "half=lower": {"model": block + t + "_bottom"}, "half=upper": {"model": block + t + "_top"}}})
        write(os.path.join(ASSETS, "models", "item", t + ".json"),
              {"parent": "minecraft:item/generated", "textures": {"layer0": block + t + "_top"}})
        write(os.path.join(ASSETS, "items", t + ".json"), {"model": {"type": "minecraft:model", "model": "%s:item/%s" % (NS, t)}})
    # what they drop (as the old mod's datagen had it): the dirt itself, the grass its dirt (itself with silk touch), the hydrangea
    # itself, the oleander itself from its lower half; the withered grasses and ferns nothing
    def table(name, pool):
        write(os.path.join(DATA, NS, "loot_table", "blocks", name + ".json"),
              {"type": "minecraft:block", "pools": [pool], "random_sequence": "%s:blocks/%s" % (NS, name)})
    for name in ("withered_dirt", "hydrangea"):
        table(name, {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "%s:%s" % (NS, name)}],
                     "conditions": [{"condition": "minecraft:survives_explosion"}]})
    table("withered_grass_block", {"rolls": 1, "entries": [{"type": "minecraft:alternatives", "children": [
        {"type": "minecraft:item", "name": "%s:withered_grass_block" % NS, "condition": "minecraft:tool/can_silk_touch"},
        {"type": "minecraft:item", "name": "%s:withered_dirt" % NS}]}],
                                   "conditions": [{"condition": "minecraft:survives_explosion"}]})
    table("oleander", {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "%s:oleander" % NS}],
                       "condition": {"type": "minecraft:all_of", "terms": [
                           {"type": "minecraft:match_block", "blocks": "%s:oleander" % NS, "state": {"half": "lower"}},
                           {"type": "minecraft:survives_explosion"}]}})
    tag(os.path.join(DATA, "minecraft", "tags", "block", "mineable", "shovel.json"), ["%s:%s" % (NS, g) for g in WITHERED_GROUND])
    tag(os.path.join(DATA, "minecraft", "tags", "block", "dirt.json"), ["%s:%s" % (NS, g) for g in WITHERED_GROUND])


def main(argv):
    if len(argv) != 1:
        print(__doc__)
        return 2
    art(argv[0])
    blocks()
    eggs()
    sounds()
    structure(argv[0])
    tags()
    withered(argv[0])
    print("wrote the Decaying Kingdom's, the Champion's Graves', the Cathedral of Resurrection's and the Corrupt Altar's files")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
