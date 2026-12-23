"""Writes Jaymo's Tinkering's assets and data: tool parts, tools and stations after Tinkers' Construct (SlimeKnights, MIT).

Tinkers' textures (code, textures and binaries are all MIT) are reused; see
assets/jaymospowers/textures/item/tinkering/license_tinkers_construct.txt. Point it at the unpacked Tinkers' Construct
1.20.1 jar (the folder that holds assets/tconstruct):

    python -I tools/tinkering_assets.py <unpacked TConstruct jar>

The material, part and tool ids must match com.jaymospowers.tinkering (TinkerMaterial, PartType, ToolType).
"""
import json
import os
import shutil
import sys
import tempfile

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymospowers")
DATA = os.path.join(RES, "data", "jaymospowers")
MC_DATA = os.path.join(RES, "data", "minecraft")
NS = "jaymospowers"

# material id (= Tinkers' texture suffix), name, which parts it makes: head (and handle, binding) or binding only
MATERIALS = [
    ("wood", "Wooden", "all"), ("wood_crimson", "Crimson", "all"), ("wood_warped", "Warped", "all"),
    ("rock_stone", "Stone", "all"), ("rock_granite", "Granite", "all"), ("rock_diorite", "Diorite", "all"),
    ("rock_blackstone", "Blackstone", "all"),
    ("flint", "Flint", "all"), ("bone", "Bone", "all"), ("seared_stone", "Seared Stone", "all"),
    ("copper", "Copper", "all"), ("iron", "Iron", "all"), ("silver", "Silver", "all"), ("rose_gold", "Rose Gold", "all"),
    ("amethyst_bronze", "Amethyst Bronze", "all"), ("pig_iron", "Pig Iron", "all"), ("slimesteel", "Slimesteel", "all"),
    ("leather", "Leather", "binding"), ("string", "String", "binding"), ("vine", "Vine", "binding"),
    # (0.15.x) arrow parts only: fletching and a blaze rod shaft (Tinkers' sprite names are in TC_NAME)
    ("feather", "Feather", "fletching"), ("leaves", "Leaves", "fletching"), ("blaze_rod", "Blaze Rod", "shaft"),
]
HEADS = [m for m, _, use in MATERIALS if use == "all"]
BINDINGS = [m for m, _, use in MATERIALS if use in ("all", "binding")]
# (0.15.x) the materials each ranged part comes in (limbs and grips: the ones Tinkers gives limb and grip stats; arrow heads: any head)
LIMBS = ["wood", "wood_crimson", "wood_warped", "bone", "copper", "iron", "silver", "rose_gold", "amethyst_bronze", "pig_iron", "slimesteel"]
STRINGS = ["string", "vine", "leather"]
SHAFTS = ["wood", "wood_crimson", "wood_warped", "bone", "blaze_rod"]
FLETCHINGS = ["feather", "leaves"]
KIND_MATERIALS = {"limb": LIMBS, "grip": LIMBS, "bowstring": STRINGS, "arrow_head": HEADS, "arrow_shaft": SHAFTS, "fletching": FLETCHINGS}
# our material id to Tinkers' sprite suffix where they differ ("feather" is Tinkers' plain white fletching, no suffix)
TC_NAME = {"blaze_rod": "blaze", "leaves": "vine"}
# how much bigger than a vanilla tool the sledge hammer and cleaver look in hand
LARGE_IN_HAND = 1.5
ALL = [m for m, _, _ in MATERIALS]

# part id, name, kind, Tinkers' sprite (folder/name), offset to centre it as an item
PARTS = [
    ("pick_head", "Pick Head", "head", "pickaxe/head", (-2, 1)),
    ("small_axe_head", "Small Axe Head", "head", "hand_axe/head", (-2, 3)),
    ("adze_head", "Adze Head", "head", "pickadze/adze", (-5, 1)),
    ("small_blade", "Small Blade", "head", "parts/small_blade", (0, 0)),
    ("hammer_head", "Hammer Head", "head", "sledge_hammer/head", (-3, 3)),
    ("broad_blade", "Broad Blade", "head", "cleaver/head", (-1, 1)),
    ("broad_axe_head", "Broad Axe Head", "head", "broad_axe/blade", (0, 4)),
    ("large_plate", "Large Plate", "head", "parts/large_plate", (0, 0)),
    ("tool_handle", "Tool Handle", "handle", "parts/tool_handle", (0, 0)),
    ("tough_handle", "Tough Handle", "handle", "parts/tough_handle", (0, 0)),
    ("tool_binding", "Tool Binding", "binding", "parts/tool_binding", (0, 0)),
    ("tough_binding", "Tough Binding", "binding", "parts/tough_binding", (0, 0)),
    # (0.11.77) for swords' weapon heads (tinkering/WeaponParts), drawn from Tinkers' sword guard
    ("crossguard", "Crossguard", "handle", "sword/guard", (3, -3)),
    # (0.15.x) the ranged weapons' parts, drawn as Tinkers' part models are (its own offsets)
    ("bow_limb", "Bow Limb", "limb", "longbow/limb_bottom", (5, -2)),
    ("bow_grip", "Bow Grip", "grip", "crossbow/body", (-2, -2)),
    ("bowstring", "Bowstring", "bowstring", "parts/bowstring", (0, 0)),
    ("arrow_head", "Arrow Head", "arrow_head", "ammo/arrow_head", (-4, 3)),
    ("arrow_shaft", "Arrow Shaft", "arrow_shaft", "ammo/arrow_shaft", (1, -1)),
    ("fletching", "Fletching", "fletching", "ammo/arrow_feather", (4, -5)),
]
# parts that have no gold cast (Tinkers: the Part Builder shapes these from any material)
NO_CAST = ("bowstring", "arrow_head", "arrow_shaft", "fletching")
PART_KIND = {p[0]: p[2] for p in PARTS}
# shorter names for the Tool Station's recipe list
SHORT = {"small_axe_head": "Axe Head", "small_blade": "Blade", "large_plate": "Plate", "tool_handle": "Handle",
         "tool_binding": "Binding", "bow_limb": "Limb", "bow_grip": "Grip", "arrow_head": "Head", "arrow_shaft": "Shaft"}

# tool id, name, its parts (in order), its layers bottom to top (name, Tinkers' sprite, which part), large in hand,
# Better Combat preset, vanilla item tags
TOOLS = [
    ("pickaxe", "Pickaxe", ["pick_head", "tool_handle", "tool_binding"],
     [("handle", "pickaxe/handle", 1), ("head", "pickaxe/head", 0), ("binding", "pickaxe/binding", 2)],
     False, "pickaxe", ["pickaxes"]),
    ("hand_axe", "Hand Axe", ["small_axe_head", "tool_handle", "tool_binding"],
     [("handle", "pickaxe/handle", 1), ("head", "hand_axe/head", 0), ("binding", "hand_axe/binding", 2)],
     False, "axe", ["axes"]),
    ("mattock", "Mattock", ["small_axe_head", "tool_handle", "adze_head"],
     [("handle", "pickaxe/handle", 1), ("axe", "mattock/axe", 0), ("pick", "mattock/pick", 2)],
     False, "axe", ["axes", "shovels", "hoes"]),
    ("sword", "Sword", ["small_blade", "tool_handle", "tool_handle"],
     [("handle", "sword/handle", 1), ("head", "sword/blade", 0), ("guard", "sword/guard", 2)],
     False, "sword", ["swords"]),
    ("sledge_hammer", "Sledge Hammer", ["hammer_head", "tough_handle", "large_plate", "large_plate"],
     [("handle", "sledge_hammer/handle", 1), ("head", "sledge_hammer/head", 0), ("back", "sledge_hammer/back", 2),
      ("front", "sledge_hammer/front", 3)],
     True, "hammer", ["pickaxes"]),
    ("cleaver", "Cleaver", ["broad_blade", "tough_handle", "tough_handle", "large_plate"],
     [("handle", "cleaver/handle", 1), ("head", "cleaver/head", 0), ("shield", "cleaver/shield", 3),
      ("guard", "cleaver/guard", 2)],
     True, "claymore", ["swords"]),
    # (0.15.x) Tinkers' other melee weapons and big harvest tools. The scythe, broad axe, excavator and vein hammer are
    # held big; the layer lists follow Tinkers' own item models (a layer's number is the part its material comes from).
    # A preset with a namespace is used as it is; any other is Better Combat's own.
    ("dagger", "Dagger", ["small_blade", "tool_handle"],
     [("head", "dagger/blade", 0), ("crossguard", "dagger/crossguard", 1)],
     False, NS + ":combo_dagger", ["swords"]),
    ("kama", "Kama", ["small_blade", "tool_handle", "tool_binding"],
     [("handle", "pickaxe/handle", 1), ("head", "kama/head", 0), ("binding", "kama/binding", 2)],
     False, "sickle", ["hoes", "swords"]),
    ("scythe", "Scythe", ["broad_blade", "tough_handle", "tough_binding", "tough_handle"],
     [("accessory", "scythe/accessory", 3), ("handle", "scythe/handle", 1), ("head", "scythe/head", 0),
      ("binding", "scythe/binding", 2)],
     True, NS + ":combo_war_scythe", ["hoes", "swords"]),
    ("broad_axe", "Broad Axe", ["broad_axe_head", "tough_handle", "pick_head", "tough_binding"],
     [("handle", "broad_axe/handle", 1), ("head", "broad_axe/blade", 0), ("back", "broad_axe/back", 2),
      ("binding", "broad_axe/binding", 3)],
     True, "heavy_axe", ["axes"]),
    ("excavator", "Excavator", ["large_plate", "tough_handle", "tough_binding", "tough_handle"],
     [("handle", "excavator/handle", 1), ("head", "excavator/head", 0), ("grip", "excavator/grip", 3),
      ("binding", "excavator/binding", 2)],
     True, "hammer", ["shovels"]),
    ("vein_hammer", "Vein Hammer", ["hammer_head", "tough_handle", "tough_binding", "large_plate"],
     [("handle", "vein_hammer/handle", 1), ("head", "vein_hammer/head", 0), ("grip", "vein_hammer/grip", 2),
      ("front", "vein_hammer/front", 3)],
     True, "hammer", ["pickaxes"]),
    ("pickadze", "Pickadze", ["pick_head", "tool_handle", "adze_head"],
     [("handle", "pickaxe/handle", 1), ("pick", "pickadze/pick", 0), ("adze", "pickadze/adze", 2)],
     False, "pickaxe", ["pickaxes", "shovels"]),
    ("war_pick", "War Pick", ["pick_head", "tough_handle", "tool_binding"],
     [("body", "war_pick/body", 1), ("limb", "war_pick/limb", 0)],
     False, "pickaxe", ["pickaxes"]),
    ("minotaur_axe", "Minotaur Axe", ["small_axe_head", "small_axe_head", "tool_handle"],
     [("handle", "pickaxe/handle", 2), ("front", "minotaur_axe/front", 0), ("back", "minotaur_axe/back", 1)],
     False, "double_axe", ["axes"]),
    ("battlesign", "Battlesign", ["large_plate", "tough_handle"],
     [("handle", "battlesign/handle", 1), ("head", "battlesign/head", 0)],
     False, "mace", []),
]

# (0.15.x) the ranged tools (tinkering/ToolType, tinkering/ranged): id, name, Better Combat preset (a melee one only), vanilla item
# tags, Fabric's convention tags. Their models are written by ranged_tools() below.
RANGED = [
    ("longbow", "Longbow", None, ["enchantable/bow"], ["tools/bow", "tools/ranged_weapon"]),
    ("crossbow", "Crossbow", None, ["enchantable/crossbow"], ["tools/crossbow", "tools/ranged_weapon"]),
    ("box_crossbow", "Box Crossbow", None, ["enchantable/crossbow"], ["tools/crossbow", "tools/ranged_weapon"]),
    ("javelin", "Javelin", "bettercombat:spear", [], ["tools/ranged_weapon"]),
    ("arrow", "Arrow", None, ["arrows"], []),
    ("throwing_axe", "Throwing Axe", None, [], ["tools/ranged_weapon"]),
    ("shuriken", "Shuriken", None, [], ["tools/ranged_weapon"]),
    ("fishing_rod", "Fishing Rod", None, ["enchantable/fishing"], ["tools/fishing_rod"]),
]
C_DATA = os.path.join(RES, "data", "c")

TRAITS = {
    "cultivated": ("Cultivated", "Repairs go 50% further."),
    "stonebound": ("Stonebound", "Mines faster and hits softer the more worn it is."),
    "jagged": ("Jagged", "Hits harder the more worn it is."),
    "pierce": ("Piercing", "Part of each hit goes straight through armour."),
    "dwarven": ("Dwarven", "Mines faster the deeper you are."),
    "magnetic": ("Magnetic", "Pulls in nearby drops after you mine or kill."),
    "tanned": ("Tanned", "Never loses more than 1 durability at a time."),
    "stringy": ("Stringy", "Sometimes takes a knock without wearing."),
    "solar_powered": ("Solar Powered", "In sunlight it often takes a knock without wearing."),
    "smite": ("Smite", "Crushes the undead."),
    "severing": ("Severing", "Sometimes takes a head off what it kills."),
    "stripping": ("Stripping", "Strips logs like an axe."),
    "tilling": ("Tilling", "Tills soil like a hoe."),
    "sweeping": ("Sweeping", "Its swings cut through a crowd."),
    "area": ("Wide Swing", "Breaks the blocks round the one you mined at once (sneak to break just one)."),
    "searing": ("Searing", "Hits harder on anything that can burn."),
    "enhanced": ("Enhanced", "One more modifier slot."),
    "crumbling": ("Crumbling", "Digs faster through blocks that need no tool."),
    "tasty": ("Tasty", "When you're hungry you sometimes take a bite of it."),
    "overslime": ("Overslime", "Slowly mends itself while you carry it."),
    "padded": ("Padded", "Most of a hit's knockback is kept off, so what you hit stays in reach."),
    "offhand_attack": ("Dual Wield", "Held in the off hand, right mouse swings it at what you're looking at."),
    "shears": ("Shearing", "Shears sheep and the like; leaves, webs and grass it cuts drop themselves."),
    "harvest": ("Harvest", "Grown crops it breaks or right clicks are picked and replanted, across its whole area."),
    "pathing": ("Pathing", "Flattens grass into paths, like a shovel."),
    "knockback": ("Knockback", "Hits knock what they hit further back."),
    "war_charge": ("War Charge", "Each block mined charges it; the next hit spends the charges as extra damage."),
    "charge_attack": ("Charge Attack", "Hits hard while you sprint."),
    "blocking": ("Blocking", "Hold right mouse to block half the damage that comes at your front."),
    "bonking": ("Bonking", "Hold the guard up, then let go to bonk what's in front of you away."),
    "timber": ("Timber", "Fells a whole tree when you cut a log of it (sneak to cut just one)."),
    "vein": ("Vein Mining", "Mines the whole vein of ore when you break a piece of it."),
    "aerodynamic": ("Aerodynamic", "Fletching that flies truer: arrows, and what is thrown, scatter less."),
}

# modifier id, name, what it does (the items are in com.jaymospowers.tinkering.Modifier)
MODIFIERS = [
    ("haste", "Haste", "Mines faster (redstone block)."),
    ("sharpness", "Sharpness", "Hits harder (quartz block)."),
    ("luck", "Luck", "Fortune on tools, looting on blades (lapis block)."),
    ("silky", "Silky", "Silk touch (cobweb and gold block)."),
    ("fiery", "Fiery", "Sets what it hits alight (blaze rod)."),
    ("knockback", "Knockback", "Knocks what it hits back (piston)."),
    ("reinforced", "Reinforced", "Wears more slowly (obsidian)."),
    ("diamond", "Diamond", "+500 durability, a little more attack, mines like diamond."),
    ("emerald", "Emerald", "+50% durability, mines at least like iron."),
    ("netherite", "Netherite", "+20% durability, more attack, mines like netherite, won't burn (needs Diamond)."),
]

# molten id, name, Tinkers' fluid folder (under textures/fluid), or None for a tinted plain molten texture
MOLTEN = [
    ("iron", "Molten Iron", "molten/ore/iron"), ("gold", "Molten Gold", "molten/ore/gold"),
    ("copper", "Molten Copper", "molten/ore/copper"), ("silver", "Molten Silver", "molten/compat_ore/silver"),
    ("amethyst", "Molten Amethyst", "molten/ore/amethyst"),
    ("rose_gold", "Molten Rose Gold", "molten/alloy/rose_gold"),
    ("amethyst_bronze", "Molten Amethyst Bronze", "molten/alloy/amethyst_bronze"),
    ("pig_iron", "Molten Pig Iron", "molten/alloy/pig_iron"), ("slimesteel", "Molten Slimesteel", "molten/alloy/slimesteel"),
    ("slime", "Liquid Slime", "slime/earth"), ("honey", "Honey", "food/honey"), ("blood", "Blood", None),
]
BLOOD_TINT = (120, 8, 8)
# plain fluids tinted: molten id to (r, g, b)
TINTS = {"blood": BLOOD_TINT}

# alloy ingots: our id, Tinkers' texture
INGOTS = [("rose_gold_ingot", "Rose Gold Ingot", "rose_gold_ingot"),
          ("amethyst_bronze_ingot", "Amethyst Bronze Ingot", "amethyst_bronze_ingot"),
          ("pig_iron_ingot", "Pig Iron Ingot", "pigiron_ingot"), ("slimesteel_ingot", "Slimesteel Ingot", "slimesteel_ingot")]
CASTS = ["ingot", "nugget"] + [p[0] for p in PARTS if p[0] not in NO_CAST]
# casts Tinkers has no sprite for
CAST_SPRITE = {"crossguard": "tool_binding"}

# (0.11.77) weapon casts (tinkering/WeaponParts)
WEAPON_CAST_LANG = {
    "item.jaymospowers.weapon_cast": "Weapon Cast",
    "tooltip.jaymospowers.tinkering.weapon_cast.makes": "Casts: %s",
    "tooltip.jaymospowers.tinkering.weapon_cast.blank": "Pour gold over a weapon head on a casting table to make its cast.",
}

SMELTERY_LANG = {
    "block.jaymospowers.grout": "Grout",
    "block.jaymospowers.seared_bricks": "Seared Bricks",
    "block.jaymospowers.seared_glass": "Seared Glass",
    "block.jaymospowers.smeltery_controller": "Smeltery Controller",
    "block.jaymospowers.seared_drain": "Seared Drain",
    "block.jaymospowers.seared_faucet": "Seared Faucet",
    "block.jaymospowers.casting_table": "Casting Table",
    "block.jaymospowers.casting_basin": "Casting Basin",
    "block.jaymospowers.seared_tank": "Seared Tank",
    "block.jaymospowers.seared_melter": "Seared Melter",
    "block.jaymospowers.seared_channel": "Seared Channel",
    "block.jaymospowers.nether_grout": "Nether Grout",
    "block.jaymospowers.scorched_bricks": "Scorched Bricks",
    "block.jaymospowers.scorched_glass": "Scorched Glass",
    "block.jaymospowers.foundry_controller": "Foundry Controller",
    "block.jaymospowers.scorched_drain": "Scorched Drain",
    "block.jaymospowers.scorched_alloyer": "Scorched Alloyer",
    "item.jaymospowers.scorched_brick": "Scorched Brick",
    "container.jaymospowers.foundry": "Foundry",
    "gui.jaymospowers.foundry.unformed": "Not a foundry yet: it needs a floor of scorched bricks and scorched walls all round an open space, with this controller in the wall.",
    "message.jaymospowers.molten.holds": "%s: %s",
    "message.jaymospowers.molten.empty": "Empty",
    "message.jaymospowers.melter.full": "The melter is full.",
    "item.jaymospowers.seared_brick": "Seared Brick",
    "container.jaymospowers.smeltery": "Smeltery",
    "message.jaymospowers.smeltery.unformed": "The smeltery isn't complete yet.",
    "gui.jaymospowers.smeltery.unformed": "Not a smeltery yet: it needs a floor of seared bricks and seared walls all round an open space, with this controller in the wall.",
    "gui.jaymospowers.smeltery.to_bottom": "Click to pour this one first",
    "gui.jaymospowers.smeltery.capacity": "%s of %s",
    "gui.jaymospowers.smeltery.fuel": "Lava: %s / %s mB",
    "gui.jaymospowers.smeltery.fuel_hint": "Put lava buckets in the slot above",
    "molten.jaymospowers.mb": "%s mB",
    "molten.jaymospowers.ingot": "%s ingot",
    "molten.jaymospowers.ingots": "%s ingots",
    "molten.jaymospowers.and": "%s, %s",
    "tooltip.jaymospowers.tinkering.cast": "Set it on a casting table and pour metal over it.",
    "gui.jaymospowers.part_builder.cast": "%s parts are cast: melt it in a smeltery and pour it over a cast.",
    "gui.jaymospowers.tool_station.modify": "Adding %s (%s slots left after)",
    "gui.jaymospowers.tool_station.max": "%s is as high as it goes",
    "gui.jaymospowers.tool_station.no_slots": "No modifier slots free: level the tool up to earn more",
    "gui.jaymospowers.tool_station.clash": "%s and %s don't go together",
    "gui.jaymospowers.tool_station.needs": "Needs %s first",
    "gui.jaymospowers.tool_station.weapon": "%s doesn't go on this weapon",
    "gui.jaymospowers.tool_station.embed": "Setting diamonds along its edge",
    "tooltip.jaymospowers.tinkering.level": "Level %s (%s / %s xp)",
    "tooltip.jaymospowers.tinkering.level_max": "Level %s (top level)",
    "tooltip.jaymospowers.tinkering.slots": "Modifier slots: %s of %s free",
    "message.jaymospowers.tinkering.level_up": "Your %s reached level %s: one more modifier slot!",
}

STAT_LANG = {
    "tooltip.jaymospowers.tinkering.materials": "Materials: %s",
    "tooltip.jaymospowers.tinkering.durability": "Durability: %s / %s",
    "tooltip.jaymospowers.tinkering.broken": "Broken! Repair it at a Tool Station.",
    "tooltip.jaymospowers.tinkering.mining_speed": "Mining Speed: %s",
    "tooltip.jaymospowers.tinkering.mining_tier": "Mining Tier: %s",
    "tooltip.jaymospowers.tinkering.attack": "Attack Damage: %s",
    "tooltip.jaymospowers.tinkering.attack_speed": "Attack Speed: %s",
    "tooltip.jaymospowers.tinkering.handle_durability": "Durability: %s",
    "tooltip.jaymospowers.tinkering.handle_speed": "Mining Speed: %s",
    "tooltip.jaymospowers.tinkering.handle_attack": "Attack Damage: %s",
    "tooltip.jaymospowers.tinkering.handle_attack_speed": "Attack Speed: %s",
    "tooltip.jaymospowers.tinkering.binding_only": "Its trait is all a binding gives.",
    "tooltip.jaymospowers.tinkering.part_trait_only": "Its trait is all this part gives.",
    "tooltip.jaymospowers.tinkering.draw_speed": "Draw Speed: %s",
    "tooltip.jaymospowers.tinkering.velocity": "Velocity: %s",
    "tooltip.jaymospowers.tinkering.accuracy": "Accuracy: %s",
    "tooltip.jaymospowers.tinkering.projectile_damage": "Projectile Damage: %s",
    "tooltip.jaymospowers.tinkering.trait": "%s: %s",
    "tooltip.jaymospowers.tinkering.cost": "Costs %s material",
    "tooltip.jaymospowers.tinkering.shift": "Hold Shift to see what its traits do",
    "tooltip.jaymospowers.tinkering.pattern": "Shape tool parts from it at a Part Builder.",
    "tooltip.jaymospowers.tinkering.part_of": "Used in: %s",
    "tier.jaymospowers.wood": "Wood", "tier.jaymospowers.stone": "Stone", "tier.jaymospowers.iron": "Iron",
    "tier.jaymospowers.diamond": "Diamond", "tier.jaymospowers.netherite": "Netherite",
    "gui.jaymospowers.part_builder.pick": "Pick a part to shape",
    "gui.jaymospowers.part_builder.material": "Put in a material",
    "gui.jaymospowers.part_builder.pattern": "Put in a pattern",
    "gui.jaymospowers.part_builder.cannot": "%s can't make a %s",
    "gui.jaymospowers.part_builder.need": "Needs %s %s (you have %s)",
    "gui.jaymospowers.part_builder.value": "%s: %s per item",
    "gui.jaymospowers.part_builder.unknown": "That isn't a tool material",
    "gui.jaymospowers.tool_station.recipes": "Put in the parts for:",
    "gui.jaymospowers.tool_station.repair": "Repairing with %s",
    "gui.jaymospowers.tool_station.swap": "Swapping in a new %s",
    "gui.jaymospowers.tool_station.recipe": "%s: %s",
    "message.jaymospowers.tinkering.busy": "Someone else is using this table.",
    "container.jaymospowers.part_builder": "Part Builder",
    "container.jaymospowers.tool_station": "Tool Station",
    "block.jaymospowers.part_builder": "Part Builder",
    "block.jaymospowers.tool_station": "Tool Station",
    "item.jaymospowers.pattern": "Pattern",
    "itemGroup.jaymospowers.tinkering": "Jaymo's Tinkering",
    "jaymospowers.tinkering.named": "%s %s",
}


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        if isinstance(data, str):
            f.write(data)
        else:
            json.dump(data, f, indent=2)
            f.write("\n")


TOOL_TEXTURES = ("assets", "tconstruct", "textures", "item", "tool")
# (0.15.x) the grey levels Tinkers' tool templates are drawn in, and the sprites that show how a material colours each kind of part
GREYS = (63, 102, 140, 178, 216, 255)
DONORS = {"head": "pickaxe/head", "handle": "pickaxe/handle", "binding": "pickaxe/binding"}
DERIVED = tempfile.mkdtemp(prefix="tinkering_sprites_")


def palette(tcon, mat, kind):
    """The colour a material gives each grey of a template for this kind of part, read off a tool every material has."""
    donor = DONORS[kind]
    base = os.path.join(tcon, *TOOL_TEXTURES)
    paint = os.path.join(base, donor + "_tconstruct_" + mat + ".png")
    template = os.path.join(base, donor + ".png")
    if not (os.path.exists(paint) and os.path.exists(template)):
        return None
    t, p = Image.open(template).convert("RGBA"), Image.open(paint).convert("RGBA")
    known = {}
    for y in range(t.size[1]):
        for x in range(t.size[0]):
            tp = t.getpixel((x, y))
            if tp[3] and tp[0] == tp[1] == tp[2]:
                known[tp[0]] = p.getpixel((x, y))
    if not known:
        return None
    out = {}
    for grey in GREYS:
        below = [g for g in known if g <= grey]
        above = [g for g in known if g >= grey]
        lo, hi = (max(below) if below else None), (min(above) if above else None)
        if lo is None or hi is None or lo == hi:
            out[grey] = known[lo if lo is not None else hi]
        else:
            f = (grey - lo) / (hi - lo)
            out[grey] = tuple(round(known[lo][i] + (known[hi][i] - known[lo][i]) * f) for i in range(4))
    return out


def derived(tcon, rel, mat, kind):
    """A sprite for a material Tinkers draws none of for this tool: the tool's grey template in that material's colours."""
    template = os.path.join(tcon, *TOOL_TEXTURES, rel + ".png")
    colours = palette(tcon, mat, kind) if kind in DONORS and os.path.exists(template) else None
    if colours is None:
        return None
    im = Image.open(template).convert("RGBA")
    for y in range(im.size[1]):
        for x in range(im.size[0]):
            r, g, b, a = im.getpixel((x, y))
            if a and r == g == b:
                im.putpixel((x, y), colours[min(GREYS, key=lambda grey: abs(grey - r))])
    dest = os.path.join(DERIVED, rel.replace("/", "__") + "_" + mat + ".png")
    im.save(dest)
    return dest


def sprite(tcon, rel, mat, kind=None):
    """Tinkers' sprite for a material, or None when it has none. With a {@code kind} of part (head, handle, binding) a
    missing one is drawn from the tool's grey template in that material's colours, where there is a template."""
    if mat == "feather":
        path = os.path.join(tcon, *TOOL_TEXTURES, rel + ".png")
        return path if os.path.exists(path) else None
    path = os.path.join(tcon, *TOOL_TEXTURES, rel + "_tconstruct_" + TC_NAME.get(mat, mat) + ".png")
    if os.path.exists(path):
        return path
    return derived(tcon, rel, mat, kind) if kind else None


def copy_png(src, dest_rel):
    dest = os.path.join(ASSETS, "textures", dest_rel + ".png")
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    shutil.copyfile(src, dest)
    meta = src + ".mcmeta"
    if os.path.exists(meta):
        shutil.copyfile(meta, dest + ".mcmeta")


def model(name, parent, texture):
    write(os.path.join(ASSETS, "models", name + ".json"), {"parent": parent, "textures": {"layer0": NS + ":" + texture}})


def ref(name):
    return {"type": "minecraft:model", "model": NS + ":" + name}


def by_material(index, cases, fallback):
    return {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": index,
            "cases": [{"when": m, "model": c} for m, c in cases], "fallback": fallback}


def materials_for(kind):
    return KIND_MATERIALS.get(kind) or (HEADS if kind != "binding" else BINDINGS)


def tools(tcon):
    missing = []
    for tool, _, parts, layers, large, _, _ in TOOLS:
        for size in (["small", "large"] if large else ["small"]):
            folder = "item/tinkering/" + tool + ("/large" if size == "large" else "")
            parent = "minecraft:item/handheld" if size == "small" else NS + ":item/tinkering/large_tool"
            for layer, rel, index in layers:
                src_rel = rel if size == "small" else rel.replace("/", "/large/", 1)
                for state in ("", "_broken"):
                    base = layer + state
                    if state and not sprite(tcon, src_rel + "_broken", "iron"):
                        continue
                    for mat in materials_for(PART_KIND[parts[index]]):
                        src = sprite(tcon, src_rel + state, mat, PART_KIND[parts[index]])
                        if src is None:
                            missing.append(src_rel + state + "_" + mat)
                            continue
                        copy_png(src, folder + "/" + base + "_" + mat)
                        model(folder + "/" + base + "_" + mat, parent, folder + "/" + base + "_" + mat)
        # the item definition: layers by their part's material, broken heads when broken, big in hand for large tools
        def composite(size):
            folder = "item/tinkering/" + tool + ("/large" if size == "large" else "")
            out = []
            for layer, rel, index in layers:
                src_rel = rel if size == "small" else rel.replace("/", "/large/", 1)
                mats = [m for m in materials_for(PART_KIND[parts[index]]) if sprite(tcon, src_rel, m, PART_KIND[parts[index]])]
                whole = by_material(index, [(m, ref(folder + "/" + layer + "_" + m)) for m in mats],
                                    ref(folder + "/" + layer + "_" + mats[0]))
                if sprite(tcon, src_rel + "_broken", "iron"):
                    bmats = [m for m in mats if sprite(tcon, src_rel + "_broken", m, PART_KIND[parts[index]])]
                    broken = by_material(index, [(m, ref(folder + "/" + layer + "_broken_" + m)) for m in bmats],
                                         ref(folder + "/" + layer + "_broken_" + bmats[0]))
                    whole = {"type": "minecraft:condition", "property": "minecraft:custom_model_data", "index": 0,
                             "on_true": broken, "on_false": whole}
                out.append(whole)
            return {"type": "minecraft:composite", "models": out}
        definition = composite("small")
        if large:
            definition = {"type": "minecraft:select", "property": "minecraft:display_context",
                          "cases": [{"when": ["gui", "ground", "fixed"], "model": definition}],
                          "fallback": composite("large")}
        write(os.path.join(ASSETS, "items", "tinker_" + tool + ".json"), {"model": definition})
    if missing:
        print("no Tinkers sprite for:", ", ".join(sorted(set(missing))))
    # big tools in hand: their 32px sprites held like a vanilla tool, half again as big (Tinkers' own doubled transforms
    # assume its baked large quads and come out far too big here)
    big = LARGE_IN_HAND
    write(os.path.join(ASSETS, "models", "item", "tinkering", "large_tool.json"), {
        "parent": "minecraft:item/handheld",
        "display": {
            "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 5.0, 0.5], "scale": [0.85 * big, 0.85 * big, 0.85]},
            "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, 5.0, 0.5], "scale": [0.85 * big, 0.85 * big, 0.85]},
            "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.6, 1.13], "scale": [0.68 * big, 0.68 * big, 0.68]},
            "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.6, 1.13], "scale": [0.68 * big, 0.68 * big, 0.68]},
        }})


def fishing_rod(tcon):
    """The fishing rod: the rod (a limb), the line (a bowstring) and the hook (an arrow head). With the hook out the line and
    hook show cast; broken, the line hangs and the hook is bent. Tinkers draws the hook in few materials: the rest are its grey
    template in the material's colours."""
    done = set()
    rod = "minecraft:item/handheld_rod"

    def look(state):
        return composite(
            layer(tcon, "fishing_rod", "rod", "fishing_rod/rod", 0, "limb", rod, done),
            layer(tcon, "fishing_rod", "string" + state, "fishing_rod/string" + state, 1, "bowstring", rod, done),
            layer(tcon, "fishing_rod", "hook" + state, "fishing_rod/hook" + state, 2, "arrow_head", rod, done))
    cast = {"type": "minecraft:condition", "property": "minecraft:fishing_rod/cast", "on_true": look("_cast"), "on_false": look("")}
    # in a hand the line hangs and swings from the tip (client/fishing/RodSwing), so the rod is drawn without one
    cast = {"type": "minecraft:select", "property": "minecraft:display_context",
            "cases": [{"when": ["thirdperson_lefthand", "thirdperson_righthand", "firstperson_lefthand", "firstperson_righthand"],
                       "model": look("_cast")}], "fallback": cast}
    write(os.path.join(ASSETS, "items", "tinker_fishing_rod.json"), {"model": broken_or(look("_broken"), cast)})


def shifted(src, offset):
    im = Image.open(src).convert("RGBA")
    out = Image.new("RGBA", im.size, (0, 0, 0, 0))
    out.paste(im, offset, im)
    return out


def layer(tcon, tool, name, rel, index, kind, parent, done):
    """One layer of a ranged tool: its sprite and model in every material that has one, and the model that picks between them."""
    folder = "item/tinkering/" + tool
    derive = "head" if kind in ("head", "arrow_head") else kind if kind in DONORS else None
    mats = [m for m in materials_for(kind) if sprite(tcon, rel, m, derive)]
    if not mats:
        print("no sprites at all for", tool, rel)
        return None
    for mat in mats:
        if (folder, name, mat) not in done:
            done.add((folder, name, mat))
            copy_png(sprite(tcon, rel, mat, derive), folder + "/" + name + "_" + mat)
            model(folder + "/" + name + "_" + mat, parent, folder + "/" + name + "_" + mat)
    return by_material(index, [(m, ref(folder + "/" + name + "_" + m)) for m in mats], ref(folder + "/" + name + "_" + mats[0]))


def plain(tcon, tool, name, rel, parent):
    """A layer that doesn't change with the material (the loaded crossbow's bolt)."""
    folder = "item/tinkering/" + tool
    copy_png(os.path.join(tcon, *TOOL_TEXTURES, rel + ".png"), folder + "/" + name)
    model(folder + "/" + name, parent, folder + "/" + name)
    return ref(folder + "/" + name)


def composite(*nodes):
    return {"type": "minecraft:composite", "models": [n for n in nodes if n]}


def broken_or(broken, whole):
    return {"type": "minecraft:condition", "property": "minecraft:custom_model_data", "index": 0, "on_true": broken, "on_false": whole}


def pulling(whole, stages, property_, scale, thresholds):
    """The model while it's held: the idle one, or one of the pulling stages by how long (or how far) it's been drawn."""
    entries = [{"threshold": t, "model": m} for t, m in zip(thresholds, stages[1:])]
    dispatch = {"type": "minecraft:range_dispatch", "property": property_, "entries": entries, "fallback": stages[0]}
    if scale:
        dispatch["scale"] = scale
    return {"type": "minecraft:condition", "property": "minecraft:using_item", "on_false": whole, "on_true": dispatch}


def box_crossbow(crossbow_model):
    """The box-fed crossbow (tinkering/ranged/BoxCrossbow): the crossbow's model with the box on every state, showing bolts
    while it holds some. The box is our own drawing (textures/item/box_crossbow, outside the folders this script clears), and
    the pull stages stretch over its load, twice a crossbow's."""
    cross = "minecraft:item/crossbow"
    for name in ("box", "box_loaded"):
        model("item/box_crossbow/" + name, cross, "item/box_crossbow/" + name)
    box = {"type": "minecraft:condition", "property": "minecraft:has_component", "component": NS + ":box_crossbow_box",
           "on_true": ref("item/box_crossbow/box_loaded"), "on_false": ref("item/box_crossbow/box")}

    def walk(node):
        if isinstance(node, list):
            return [walk(n) for n in node]
        if not isinstance(node, dict):
            return node
        out = {k: walk(v) for k, v in node.items()}
        if out.get("type") == "minecraft:composite":
            out["models"] = out["models"] + [box]
        if out.get("property") == "minecraft:crossbow/pull":
            out["scale"] = 0.5
        return out
    return walk(crossbow_model)


def ranged_tools(tcon):
    done = set()
    items = os.path.join(ASSETS, "items")

    # longbow: two limbs, the grip and the string; the limbs bend and the string draws back over three stages
    bow = "minecraft:item/bow"

    def longbow(suffix, string=None):
        string = suffix if string is None else string
        return composite(
            layer(tcon, "longbow", "limb_bottom" + suffix, "longbow/limb_bottom" + suffix, 0, "limb", bow, done),
            layer(tcon, "longbow", "limb_top" + suffix, "longbow/limb_top" + suffix, 1, "limb", bow, done),
            layer(tcon, "longbow", "bowstring" + string, "longbow/bowstring" + string, 3, "bowstring", bow, done),
            layer(tcon, "longbow", "grip", "longbow/grip", 2, "grip", bow, done))
    idle = longbow("")
    stages = [longbow("_1"), longbow("_2"), longbow("_3")]
    write(os.path.join(items, "tinker_longbow.json"), {"model": broken_or(
        longbow("", "_broken"), pulling(idle, stages, "minecraft:use_duration", 0.05, [0.6, 1.0]))})

    # crossbow: limb, body (the grip) and string; loaded it shows its bolt (or a rocket)
    cross = "minecraft:item/crossbow"

    def crossbow(string, *extra):
        return composite(
            layer(tcon, "crossbow", "limb", "crossbow/limb", 0, "limb", cross, done),
            layer(tcon, "crossbow", "body", "crossbow/body", 1, "grip", cross, done),
            layer(tcon, "crossbow", "bowstring" + string, "crossbow/bowstring" + string, 2, "bowstring", cross, done), *extra)
    stages = [crossbow("_1"), crossbow("_2"), crossbow("_3")]
    loaded = {"type": "minecraft:select", "property": "minecraft:charge_type", "cases": [
        {"when": "arrow", "model": crossbow("_3", plain(tcon, "crossbow", "bolt", "crossbow/arrow", cross))},
        {"when": "rocket", "model": crossbow("_3", plain(tcon, "crossbow", "rocket", "crossbow/firework", cross))}],
        "fallback": pulling(crossbow(""), stages, "minecraft:crossbow/pull", None, [0.58, 1.0])}
    write(os.path.join(items, "tinker_crossbow.json"), {"model": broken_or(crossbow("_broken"), loaded)})
    write(os.path.join(items, "tinker_box_crossbow.json"), {"model": box_crossbow(broken_or(crossbow("_broken"), loaded))})

    # javelin: handle, grip, head and the guard (a limb), small in the hand's gui and big held, like the other long tools
    def javelin(size, broken):
        folder = "javelin/large/" if size == "large" else "javelin/"
        parent = "minecraft:item/handheld" if size == "small" else NS + ":item/tinkering/large_tool"
        tag = "" if size == "small" else "_large"
        return composite(
            layer(tcon, "javelin", "handle" + tag, folder + "handle", 1, "handle", parent, done),
            layer(tcon, "javelin", "grip" + tag, folder + "grip", 3, "grip", parent, done),
            layer(tcon, "javelin", "head" + ("_broken" if broken else "") + tag, folder + "head" + ("_broken" if broken else ""), 0, "head", parent, done),
            layer(tcon, "javelin", "guard" + tag, folder + "guard", 2, "limb", parent, done))
    small, big = broken_or(javelin("small", True), javelin("small", False)), broken_or(javelin("large", True), javelin("large", False))
    write(os.path.join(items, "tinker_javelin.json"), {"model": {
        "type": "minecraft:select", "property": "minecraft:display_context",
        "cases": [{"when": ["gui", "ground", "fixed"], "model": small}], "fallback": big}})

    # the arrow, throwing axe and shuriken: layers by material, nothing else
    gen = "minecraft:item/generated"
    write(os.path.join(items, "tinker_arrow.json"), {"model": composite(
        layer(tcon, "arrow", "shaft", "ammo/arrow_shaft", 1, "arrow_shaft", gen, done),
        layer(tcon, "arrow", "head", "ammo/arrow_head", 0, "arrow_head", gen, done),
        layer(tcon, "arrow", "feather", "ammo/arrow_feather", 2, "fletching", gen, done))})
    write(os.path.join(items, "tinker_throwing_axe.json"), {"model": composite(
        layer(tcon, "throwing_axe", "shaft", "ammo/arrow_shaft", 1, "arrow_shaft", "minecraft:item/handheld", done),
        layer(tcon, "throwing_axe", "head", "ammo/axe_head", 0, "arrow_head", "minecraft:item/handheld", done))})
    write(os.path.join(items, "tinker_shuriken.json"), {"model": composite(
        layer(tcon, "shuriken", "bottom", "ammo/shuriken_bottom", 1, "arrow_head", gen, done),
        layer(tcon, "shuriken", "top", "ammo/shuriken_top", 0, "arrow_head", gen, done))})


def parts(tcon):
    for part, _, kind, rel, offset in PARTS:
        cases = []
        for mat in materials_for(kind):
            src = sprite(tcon, rel, mat, "head" if kind == "arrow_head" else None)
            if src is None:
                print("no part sprite for", part, mat)
                continue
            name = "item/tinkering/part/" + part + "_" + mat
            dest = os.path.join(ASSETS, "textures", name + ".png")
            os.makedirs(os.path.dirname(dest), exist_ok=True)
            shifted(src, offset).save(dest)
            if os.path.exists(src + ".mcmeta"):
                shutil.copyfile(src + ".mcmeta", dest + ".mcmeta")
            model(name, "minecraft:item/generated", name)
            cases.append((mat, ref(name)))
        write(os.path.join(ASSETS, "items", part + ".json"), {"model": by_material(0, cases, cases[0][1])})


def stations(tcon):
    tex = os.path.join(tcon, "assets", "tconstruct", "textures")
    for name in ("part_builder_top", "tinker_station_top", "side", "bottom"):
        copy_png(os.path.join(tex, "block", "table", name + ".png"), "block/tinkering/" + name)
    table = json.load(open(os.path.join(tcon, "assets", "tconstruct", "models", "block", "table", "table.json")))
    write(os.path.join(ASSETS, "models", "block", "tinkering", "table.json"), table)
    for block, top in (("part_builder", "part_builder_top"), ("tool_station", "tinker_station_top")):
        t = NS + ":block/tinkering/"
        write(os.path.join(ASSETS, "models", "block", "tinkering", block + ".json"), {
            "parent": NS + ":block/tinkering/table",
            "textures": {"particle": t + top, "top": t + top, "side": t + "side", "leg": t + "side",
                         "bottom": t + "bottom", "legBottom": t + "bottom"}})
        write(os.path.join(ASSETS, "blockstates", block + ".json"),
              {"variants": {"": {"model": NS + ":block/tinkering/" + block}}})
        write(os.path.join(ASSETS, "items", block + ".json"), {"model": ref("block/tinkering/" + block)})
    copy_png(os.path.join(tex, "item", "materials", "pattern.png"), "item/tinkering/pattern")
    model("item/tinkering/pattern", "minecraft:item/generated", "item/tinkering/pattern")
    write(os.path.join(ASSETS, "items", "pattern.json"), {"model": ref("item/tinkering/pattern")})
    # the screens: the Part Builder's as it is; the Tool Station's without the armour column (our part slots move)
    copy_png(os.path.join(tex, "gui", "part_builder.png"), "gui/tinkering/part_builder")
    station = Image.open(os.path.join(tex, "gui", "tinker.png")).convert("RGBA")
    fill = station.getpixel((60, 10))
    for x in range(130, 170):
        for y in range(18, 92):
            station.putpixel((x, y), fill)
    # one slot frame to draw under each part slot, kept off to the side of the sheet
    slot = station.crop((7, 101, 25, 119))
    station.paste(slot, (0, 238))
    dest = os.path.join(ASSETS, "textures", "gui", "tinkering", "tool_station.png")
    station.save(dest)
    for icon in [p[0] for p in PARTS] + [t[0] for t in TOOLS] + ["pattern"]:
        src = os.path.join(tex, "gui", "tinker_pattern", icon + ".png")
        if os.path.exists(src):
            copy_png(src, "gui/tinkering/icon/" + icon)
        elif icon == "crossguard":
            # (0.11.77) Tinkers has no pattern icon for it: the guard's outline in the icons' grey
            guard = shifted(sprite(tcon, "sword/guard", "iron"), (3, -3))
            out = Image.new("RGBA", guard.size, (0, 0, 0, 0))
            for y in range(guard.size[1]):
                for x in range(guard.size[0]):
                    if guard.getpixel((x, y))[3] > 0:
                        out.putpixel((x, y), (50, 50, 50, 255))
            dest = os.path.join(ASSETS, "textures", "gui", "tinkering", "icon", "crossguard.png")
            out.save(dest)
        else:
            print("no icon for", icon)
    shutil.copyfile(os.path.join(os.path.dirname(os.path.abspath(__file__)), "tinkers_license.txt"),
                    os.path.join(ASSETS, "textures", "item", "tinkering", "license_tinkers_construct.txt"))


def smeltery(tcon):
    tex = os.path.join(tcon, "assets", "tconstruct", "textures")
    models_dir = os.path.join(tcon, "assets", "tconstruct", "models", "block", "template")
    shutil.rmtree(os.path.join(ASSETS, "textures", "block", "tinkering", "molten"), ignore_errors=True)
    t = NS + ":block/tinkering/"
    block_tex = {
        "grout": "block/grout", "seared_bricks": "block/smeltery/seared/bricks", "seared_stone": "block/smeltery/seared/stone",
        "seared_glass": "block/smeltery/seared_glass", "smeltery_inactive": "block/smeltery/controller/smeltery_inactive",
        "smeltery_active": "block/smeltery/controller/smeltery_active", "drain": "block/smeltery/io/drain_front_active",
        "table_top": "block/smeltery/casting/table_top", "table_side": "block/smeltery/casting/table_side",
        "table_bottom": "block/smeltery/casting/table_bottom", "basin_top": "block/smeltery/casting/basin_top",
        "basin_side": "block/smeltery/casting/basin_side", "basin_bottom": "block/smeltery/casting/basin_bottom",
    }
    for name, rel in block_tex.items():
        copy_png(os.path.join(tex, rel + ".png"), "block/tinkering/" + name)

    def block_model(name, data):
        write(os.path.join(ASSETS, "models", "block", "tinkering", name + ".json"), data)

    def simple(block, model_name=None):
        model_name = model_name or block
        write(os.path.join(ASSETS, "blockstates", block + ".json"), {"variants": {"": {"model": t + model_name}}})
        write(os.path.join(ASSETS, "items", block + ".json"), {"model": ref("block/tinkering/" + model_name)})

    for block in ("grout", "seared_bricks", "seared_glass"):
        block_model(block, {"parent": "minecraft:block/cube_all", "textures": {"all": t + block}})
        simple(block)
    rotations = {"north": 0, "east": 90, "south": 180, "west": 270}
    for lit in ("inactive", "active"):
        block_model("smeltery_" + lit, {"parent": "minecraft:block/orientable", "textures": {
            "top": t + "seared_bricks", "side": t + "seared_bricks", "front": t + "smeltery_" + lit}})
    write(os.path.join(ASSETS, "blockstates", "smeltery_controller.json"), {"variants": {
        "facing=%s,lit=%s" % (f, str(lit).lower()): {"model": t + ("smeltery_active" if lit else "smeltery_inactive"), "y": r}
        for f, r in rotations.items() for lit in (False, True)}})
    write(os.path.join(ASSETS, "items", "smeltery_controller.json"), {"model": ref("block/tinkering/smeltery_inactive")})
    block_model("seared_drain", {"parent": "minecraft:block/orientable", "textures": {
        "top": t + "seared_bricks", "side": t + "seared_bricks", "front": t + "drain"}})
    write(os.path.join(ASSETS, "blockstates", "seared_drain.json"), {"variants": {
        "facing=" + f: {"model": t + "seared_drain", "y": r} for f, r in rotations.items()}})
    write(os.path.join(ASSETS, "items", "seared_drain.json"), {"model": ref("block/tinkering/seared_drain")})
    # Tinkers' own models for the faucet, table and basin (its loader keys dropped; 26.3 picks cutout by itself)
    for template, name, textures in (("faucet", "seared_faucet", {"tex": t + "seared_stone"}),
                                     ("table", "casting_table", {"top": t + "table_top", "side": t + "table_side", "bottom": t + "table_bottom"}),
                                     ("basin", "casting_basin", {"top": t + "basin_top", "side": t + "basin_side", "bottom": t + "basin_bottom"})):
        tpl = json.load(open(os.path.join(models_dir, template + ".json")))
        tpl.pop("render_type", None)
        tpl.pop("comment", None)
        tpl["parent"] = "minecraft:block/block"
        tpl["textures"] = dict(tpl.get("textures", {}))
        tpl["textures"].update(textures)
        if "particle" in tpl["textures"] and tpl["textures"]["particle"].startswith("#"):
            tpl["textures"]["particle"] = textures[tpl["textures"]["particle"][1:]]
        block_model(name, tpl)
    # the faucet's model faces north (the drain behind it, to the south)
    write(os.path.join(ASSETS, "blockstates", "seared_faucet.json"), {"variants": {
        "facing=%s,powered=%s" % (f, p): {"model": t + "seared_faucet", "y": r}
        for f, r in rotations.items() for p in ("false", "true")}})
    write(os.path.join(ASSETS, "items", "seared_faucet.json"), {"model": ref("block/tinkering/seared_faucet")})
    for block in ("casting_table", "casting_basin"):
        simple(block)

    # items: seared brick, alloy ingots, casts
    copy_png(os.path.join(tex, "item", "materials", "seared_brick.png"), "item/tinkering/seared_brick")
    model("item/tinkering/seared_brick", "minecraft:item/generated", "item/tinkering/seared_brick")
    write(os.path.join(ASSETS, "items", "seared_brick.json"), {"model": ref("item/tinkering/seared_brick")})
    for item, _, src in INGOTS:
        copy_png(os.path.join(tex, "item", "materials", src + ".png"), "item/tinkering/" + item)
        model("item/tinkering/" + item, "minecraft:item/generated", "item/tinkering/" + item)
        write(os.path.join(ASSETS, "items", item + ".json"), {"model": ref("item/tinkering/" + item)})
    for cast in CASTS:
        copy_png(os.path.join(tex, "item", "cast", CAST_SPRITE.get(cast, cast) + ".png"), "item/tinkering/cast/" + cast)
        model("item/tinkering/cast/" + cast, "minecraft:item/generated", "item/tinkering/cast/" + cast)
        write(os.path.join(ASSETS, "items", cast + "_cast.json"), {"model": ref("item/tinkering/cast/" + cast)})
    # (0.15.138) the weapon cast's look (one per redrawn head, else the small blade's) is written by tools/weapon_parts_assets.py

    # molten metal: animated in the world (block atlas), its first frame for the screen
    def save_molten(im, mcmeta, mid):
        dest = os.path.join(ASSETS, "textures", "block", "tinkering", "molten", mid + ".png")
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        im.save(dest)
        write(dest + ".mcmeta", mcmeta)
        gui = os.path.join(ASSETS, "textures", "gui", "tinkering", "molten", mid + ".png")
        os.makedirs(os.path.dirname(gui), exist_ok=True)
        im.crop((0, 0, 16, 16)).save(gui)

    for mid, _, folder in MOLTEN:
        src = os.path.join(tex, "fluid", folder if folder else "molten", "still.png")
        im = Image.open(src).convert("RGBA")
        if mid in TINTS:
            tint = TINTS[mid]
            px = im.load()
            for y in range(im.size[1]):
                for x in range(im.size[0]):
                    r, g, b, a = px[x, y]
                    px[x, y] = (min(255, r * tint[0] // 255), min(255, g * tint[1] // 255 + 4), min(255, b * tint[2] // 255 + 4), a)
        save_molten(im, open(src + ".mcmeta").read(), mid)
    lava = os.path.join(tex, "fluid", "molten", "blaze", "still.png")
    Image.open(lava).convert("RGBA").crop((0, 0, 16, 16)).save(os.path.join(ASSETS, "textures", "gui", "tinkering", "molten", "lava.png"))
    copy_png(os.path.join(tex, "gui", "heating_structure.png"), "gui/tinkering/smeltery")


def smeltery_extras(tcon):
    """The seared tank, melter and channel: Tinkers' own models (its loader keys dropped; our renderer draws the metal)."""
    tex = os.path.join(tcon, "assets", "tconstruct", "textures", "block", "smeltery")
    models_dir = os.path.join(tcon, "assets", "tconstruct", "models", "block", "template")
    t = NS + ":block/tinkering/"
    for name, rel in (("tank_top", "tank/tank_top"), ("tank_side", "tank/fuel_tank"), ("gauge_top", "tank/gauge_top"),
                      ("melter_side", "controller/melter_side"), ("melter_inactive", "controller/melter_inactive"),
                      ("melter_active", "controller/melter_active")):
        copy_png(os.path.join(tex, rel + ".png"), "block/tinkering/" + name)

    def template(rel, name, textures, particle):
        tpl = json.load(open(os.path.join(models_dir, rel + ".json")))
        out = {"parent": "minecraft:block/block", "textures": dict(textures, particle=t + particle), "elements": tpl["elements"]}
        for element in out["elements"]:
            element.pop("name", None)
        write(os.path.join(ASSETS, "models", "block", "tinkering", name + ".json"), out)

    rotations = {"north": 0, "east": 90, "south": 180, "west": 270}
    template("tank_knob", "seared_tank", {"top": t + "tank_top", "side": t + "tank_side"}, "tank_side")
    write(os.path.join(ASSETS, "blockstates", "seared_tank.json"), {"variants": {"": {"model": t + "seared_tank"}}})
    write(os.path.join(ASSETS, "items", "seared_tank.json"), {"model": ref("block/tinkering/seared_tank")})
    for lit in ("inactive", "active"):
        template("half_tank", "seared_melter_" + lit, {"top": t + "gauge_top", "side": t + "melter_side", "bottom": t + "seared_bricks",
                                                       "inside": t + "seared_bricks", "front": t + "melter_" + lit}, "melter_side")
    write(os.path.join(ASSETS, "blockstates", "seared_melter.json"), {"variants": {
        "facing=%s,lit=%s" % (f, str(lit).lower()): {"model": t + ("seared_melter_active" if lit else "seared_melter_inactive"), "y": r}
        for f, r in rotations.items() for lit in (False, True)}})
    write(os.path.join(ASSETS, "items", "seared_melter.json"), {"model": ref("block/tinkering/seared_melter_inactive")})
    # the channel: a centre (open underneath over a cast), and on each side an arm or a wall
    stone = {"texture": t + "seared_stone", "top": t + "seared_stone"}
    for rel in ("center", "center_out", "side", "side_wall"):
        template("channel/" + rel, "seared_channel_" + rel, stone if rel == "side" else {"texture": t + "seared_stone"}, "seared_stone")
    parts = [{"when": {"down": "false"}, "apply": {"model": t + "seared_channel_center"}},
             {"when": {"down": "true"}, "apply": {"model": t + "seared_channel_center_out"}}]
    for f, r in rotations.items():
        for joined, rel in (("false", "side_wall"), ("true", "side")):
            apply = {"model": t + "seared_channel_" + rel, "uvlock": True}
            if r:
                apply["y"] = r
            parts.append({"when": {f: joined}, "apply": apply})
    write(os.path.join(ASSETS, "blockstates", "seared_channel.json"), {"multipart": parts})
    write(os.path.join(ASSETS, "items", "seared_channel.json"), {"model": ref("block/tinkering/seared_channel_center")})
    # the scorched kind: nether grout and bricks, the foundry (a controller and drain like the smeltery's) and the alloyer
    ftex = os.path.join(tcon, "assets", "tconstruct", "textures", "block", "foundry")
    for name, rel in (("scorched_bricks", "scorched/bricks"), ("scorched_glass", "glass"), ("foundry_inactive", "controller/foundry_inactive"),
                      ("foundry_active", "controller/foundry_active"), ("scorched_drain", "io/drain_front_active"),
                      ("scorched_gauge_top", "tank/gauge_top"), ("alloyer_side", "controller/alloyer_side"),
                      ("alloyer_inactive", "controller/alloyer_inactive"), ("alloyer_active", "controller/alloyer_active")):
        copy_png(os.path.join(ftex, rel + ".png"), "block/tinkering/" + name)
    copy_png(os.path.join(tcon, "assets", "tconstruct", "textures", "block", "nether_grout.png"), "block/tinkering/nether_grout")
    copy_png(os.path.join(tcon, "assets", "tconstruct", "textures", "item", "materials", "scorched_brick.png"), "item/tinkering/scorched_brick")
    model("item/tinkering/scorched_brick", "minecraft:item/generated", "item/tinkering/scorched_brick")
    write(os.path.join(ASSETS, "items", "scorched_brick.json"), {"model": ref("item/tinkering/scorched_brick")})

    def cube(name, data):
        write(os.path.join(ASSETS, "models", "block", "tinkering", name + ".json"), data)

    for block in ("nether_grout", "scorched_bricks", "scorched_glass"):
        cube(block, {"parent": "minecraft:block/cube_all", "textures": {"all": t + block}})
        write(os.path.join(ASSETS, "blockstates", block + ".json"), {"variants": {"": {"model": t + block}}})
        write(os.path.join(ASSETS, "items", block + ".json"), {"model": ref("block/tinkering/" + block)})
    for lit in ("inactive", "active"):
        cube("foundry_" + lit, {"parent": "minecraft:block/orientable", "textures": {
            "top": t + "scorched_bricks", "side": t + "scorched_bricks", "front": t + "foundry_" + lit}})
        template(os.path.join("..", "foundry", "controller", "alloyer"), "scorched_alloyer_" + lit, {
            "top": t + "scorched_gauge_top", "side": t + "alloyer_side", "brick": t + "scorched_bricks", "front": t + "alloyer_" + lit}, "alloyer_side")
    for block, on, off in (("foundry_controller", "foundry_active", "foundry_inactive"),
                           ("scorched_alloyer", "scorched_alloyer_active", "scorched_alloyer_inactive")):
        write(os.path.join(ASSETS, "blockstates", block + ".json"), {"variants": {
            "facing=%s,lit=%s" % (f, str(lit).lower()): {"model": t + (on if lit else off), "y": r}
            for f, r in rotations.items() for lit in (False, True)}})
        write(os.path.join(ASSETS, "items", block + ".json"), {"model": ref("block/tinkering/" + off)})
    cube("scorched_drain", {"parent": "minecraft:block/orientable", "textures": {
        "top": t + "scorched_bricks", "side": t + "scorched_bricks", "front": t + "scorched_drain"}})
    write(os.path.join(ASSETS, "blockstates", "scorched_drain.json"), {"variants": {
        "facing=" + f: {"model": t + "scorched_drain", "y": r} for f, r in rotations.items()}})
    write(os.path.join(ASSETS, "items", "scorched_drain.json"), {"model": ref("block/tinkering/scorched_drain")})


def shaped(name, pattern, key, result, count=1):
    write(os.path.join(DATA, "recipe", "tinkering", name + ".json"), {
        "type": "minecraft:crafting_shaped", "category": "building", "key": key, "pattern": pattern,
        "result": {"id": result, "count": count}})


def smeltery_data():
    b = {"b": NS + ":seared_brick"}
    write(os.path.join(DATA, "recipe", "tinkering", "grout.json"), {
        "type": "minecraft:crafting_shapeless", "category": "building",
        "ingredients": ["minecraft:clay_ball", "#minecraft:sand", "minecraft:gravel"], "result": {"id": NS + ":grout", "count": 2}})
    write(os.path.join(DATA, "recipe", "tinkering", "seared_brick.json"), {
        "type": "minecraft:smelting", "category": "misc", "ingredient": NS + ":grout",
        "result": {"id": NS + ":seared_brick"}, "experience": 0.3, "cookingtime": 200})
    shaped("seared_bricks", ["bb", "bb"], b, NS + ":seared_bricks")
    shaped("seared_glass", [" b ", "bgb", " b "], dict(b, g="minecraft:glass"), NS + ":seared_glass")
    shaped("smeltery_controller", ["bbb", "b b", "bbb"], b, NS + ":smeltery_controller")
    shaped("seared_drain", ["b b", "b b", "b b"], b, NS + ":seared_drain")
    shaped("seared_faucet", ["b b", " b "], b, NS + ":seared_faucet", 2)
    shaped("casting_table", ["bbb", "b b", "b b"], b, NS + ":casting_table")
    shaped("casting_basin", ["b b", "b b", "bbb"], b, NS + ":casting_basin")
    shaped("seared_tank", ["bbb", "bgb", "bbb"], dict(b, g="minecraft:glass"), NS + ":seared_tank")
    shaped("seared_melter", ["bgb", "bbb"], dict(b, g="minecraft:glass"), NS + ":seared_melter")
    shaped("seared_channel", ["b b", "bbb"], b, NS + ":seared_channel", 3)
    s = {"s": NS + ":scorched_brick"}
    write(os.path.join(DATA, "recipe", "tinkering", "nether_grout.json"), {
        "type": "minecraft:crafting_shapeless", "category": "building",
        "ingredients": ["minecraft:magma_cream", "#minecraft:soul_fire_base_blocks", "minecraft:gravel"],
        "result": {"id": NS + ":nether_grout", "count": 2}})
    write(os.path.join(DATA, "recipe", "tinkering", "scorched_brick.json"), {
        "type": "minecraft:smelting", "category": "misc", "ingredient": NS + ":nether_grout",
        "result": {"id": NS + ":scorched_brick"}, "experience": 0.3, "cookingtime": 200})
    shaped("scorched_bricks", ["ss", "ss"], s, NS + ":scorched_bricks")
    shaped("scorched_glass", [" s ", "sqs", " s "], dict(s, q="minecraft:quartz"), NS + ":scorched_glass")
    shaped("foundry_controller", ["sss", "s s", "sss"], s, NS + ":foundry_controller")
    shaped("scorched_drain", ["s s", "s s", "s s"], s, NS + ":scorched_drain")
    shaped("scorched_alloyer", ["sqs", "sss"], dict(s, q="minecraft:quartz"), NS + ":scorched_alloyer")
    blocks = ["grout", "seared_bricks", "seared_glass", "smeltery_controller", "seared_drain", "seared_faucet",
              "casting_table", "casting_basin", "seared_tank", "seared_melter", "seared_channel", "nether_grout", "scorched_bricks",
              "scorched_glass", "foundry_controller", "scorched_drain", "scorched_alloyer"]
    for block in blocks:
        write(os.path.join(DATA, "loot_table", "blocks", block + ".json"), {
            "type": "minecraft:block", "random_sequence": NS + ":blocks/" + block,
            "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": NS + ":" + block}],
                       "condition": {"type": "minecraft:survives_explosion"}}]})
    for tag, values in (("pickaxe", [NS + ":" + x for x in blocks if not x.endswith("grout")]),
                        ("shovel", [NS + ":" + x for x in blocks if x.endswith("grout")])):
        path = os.path.join(MC_DATA, "tags", "block", "mineable", tag + ".json")
        old = json.load(open(path)) if os.path.exists(path) else {"values": []}
        write(path, {"values": old["values"] + [v for v in values if v not in old["values"]]})


# (0.8.76) Stage 3: smiths sell parts and casts (vanilla trade data, so kingdoms' smiths and MCA's sell them too).
# (profession, level, material or None for a cast, part or cast shape, emeralds, max uses, xp)
TRADES = [
    ("toolsmith", 2, "iron", "pick_head", 4, 6, 10),
    ("toolsmith", 2, None, "ingot", 6, 3, 10),
    ("toolsmith", 3, "rose_gold", "pick_head", 6, 4, 15),
    ("toolsmith", 3, None, "pick_head", 10, 3, 15),
    ("toolsmith", 4, "amethyst_bronze", "hammer_head", 14, 3, 20),
    ("toolsmith", 4, "pig_iron", "tough_handle", 10, 3, 20),
    ("toolsmith", 5, "slimesteel", "large_plate", 16, 2, 30),
    ("weaponsmith", 2, "iron", "small_blade", 4, 6, 10),
    ("weaponsmith", 3, "rose_gold", "tool_binding", 5, 4, 15),
    ("weaponsmith", 3, None, "small_blade", 10, 3, 15),
    ("weaponsmith", 4, "pig_iron", "broad_blade", 14, 3, 20),
    ("weaponsmith", 5, "slimesteel", "tough_handle", 14, 2, 30),
    ("armorer", 3, None, "large_plate", 12, 3, 15),
    ("mason", 2, None, "seared_bricks", 1, 12, 10),
]


def trades_data():
    tags = {}
    for prof, level, material, shape, price, uses, xp in TRADES:
        if shape == "seared_bricks":
            name, gives = "seared_bricks", {"id": NS + ":seared_bricks", "count": 4}
        elif material is None:
            name, gives = shape + "_cast", {"id": NS + ":" + shape + "_cast"}
        else:
            name = material + "_" + shape
            gives = {"id": NS + ":" + shape, "components": {
                NS + ":part_material": material,
                "minecraft:custom_model_data": {"strings": [material]},
                "minecraft:item_name": {"translate": "jaymospowers.tinkering.named", "with": [
                    {"translate": "material.jaymospowers." + material}, {"translate": "item.jaymospowers." + shape}]}}}
        trade = NS + ":tinkering/" + prof + "/" + name
        write(os.path.join(DATA, "villager_trade", "tinkering", prof, name + ".json"), {
            "gives": gives, "max_uses": uses, "reputation_discount": 0.05,
            "wants": {"id": "minecraft:emerald", "count": price}, "xp": xp})
        tags.setdefault((prof, level), []).append(trade)
    for (prof, level), values in tags.items():
        write(os.path.join(MC_DATA, "tags", "villager_trade", prof, "level_%d.json" % level), {"values": values})


# Andy (2026-10-13): if Tinkering can make it, the vanilla recipe goes, and gold and diamond tools and armour too
# (Tinkering's Diamond modifier gives the diamond tier). Its materials cover wood, stone, copper and iron, and its tools
# the pickaxe, axe (hand axe), shovel and hoe (mattock: digs and tills) and sword. Fabric's false load condition drops
# vanilla's file of the same id; their recipe-book advancements go too.
OFF_TIERS = ("wooden", "stone", "copper", "iron", "golden", "diamond")
OFF_TOOLS = ("pickaxe", "axe", "shovel", "hoe", "sword")
# Andy: gold and diamond armour go too (diamond tools come from Tinkering's Diamond modifier)
# (Smithing) iron, copper and gold armour is hammered at the Smithing Anvil instead (tinkering/smithing/ArmourForging)
OFF_ARMOUR = ("iron", "copper", "golden", "diamond")
ARMOUR = ("helmet", "chestplate", "leggings", "boots")
# Andy: no craftable diamond weapons at all (Armory's skip their recipe in tools/armory_assets.py, WeaponMod's are
# dropped by tinkering/Uncraftable). (0.11.77) Andy: all weapons are forged, so stone and metal spears are put together
# at the Tool Station from a Spear Tip (tinkering/WeaponParts). (0.16.18) Andy: no craftable wooden weapons either
OFF_WEAPONS = ("wooden_spear", "diamond_spear", "stone_spear", "copper_spear", "iron_spear", "golden_spear")
# (0.15.36) Andy: "All tools need crafting routes through jaymos": these are forged at the Tool Station from cast heads
# too (tinkering/WeaponParts)
OFF_FORGED_TOOLS = ("fishing_rod", "brush")


def vanilla_off():
    off = {"fabric:load_conditions": [{"condition": "fabric:false"}]}
    for folder in ("recipe", os.path.join("advancement", "recipes", "tools"), os.path.join("advancement", "recipes", "combat")):
        shutil.rmtree(os.path.join(MC_DATA, folder), ignore_errors=True)
    for tier in OFF_TIERS:
        for tool in OFF_TOOLS:
            item = tier + "_" + tool
            write(os.path.join(MC_DATA, "recipe", item + ".json"), off)
            folder = "combat" if tool == "sword" else "tools"
            write(os.path.join(MC_DATA, "advancement", "recipes", folder, item + ".json"), off)
    for tier in OFF_ARMOUR:
        for piece in ARMOUR:
            item = tier + "_" + piece
            write(os.path.join(MC_DATA, "recipe", item + ".json"), off)
            write(os.path.join(MC_DATA, "advancement", "recipes", "combat", item + ".json"), off)
    for item in OFF_WEAPONS:
        write(os.path.join(MC_DATA, "recipe", item + ".json"), off)
        write(os.path.join(MC_DATA, "advancement", "recipes", "combat", item + ".json"), off)
    for item in OFF_FORGED_TOOLS:
        write(os.path.join(MC_DATA, "recipe", item + ".json"), off)
        write(os.path.join(MC_DATA, "advancement", "recipes", "tools", item + ".json"), off)

def add_to_tag(path, value):
    old = json.load(open(path)) if os.path.exists(path) else {"values": []}
    if value not in old["values"]:
        old["values"].append(value)
    write(path, old)


def data():
    write(os.path.join(DATA, "recipe", "tinkering", "pattern.json"), {
        "type": "minecraft:crafting_shaped", "category": "misc",
        "key": {"p": "#minecraft:planks", "s": "minecraft:stick"}, "pattern": ["ps", "sp"],
        "result": {"id": NS + ":pattern", "count": 6}})
    write(os.path.join(DATA, "recipe", "tinkering", "part_builder.json"), {
        "type": "minecraft:crafting_shaped", "category": "misc",
        "key": {"p": NS + ":pattern", "w": "#minecraft:logs"}, "pattern": ["pp", "ww"],
        "result": {"id": NS + ":part_builder"}})
    write(os.path.join(DATA, "recipe", "tinkering", "tool_station.json"), {
        "type": "minecraft:crafting_shapeless", "category": "misc",
        "ingredients": [NS + ":pattern", "minecraft:crafting_table"],
        "result": {"id": NS + ":tool_station"}})
    for block in ("part_builder", "tool_station"):
        write(os.path.join(DATA, "loot_table", "blocks", block + ".json"), {
            "type": "minecraft:block", "random_sequence": NS + ":blocks/" + block,
            "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": NS + ":" + block}],
                       "condition": {"type": "minecraft:survives_explosion"}}]})
    axe_path = os.path.join(MC_DATA, "tags", "block", "mineable", "axe.json")
    axe_old = json.load(open(axe_path)) if os.path.exists(axe_path) else {"values": []}
    write(axe_path, {"values": axe_old["values"] + [v for v in (NS + ":part_builder", NS + ":tool_station") if v not in axe_old["values"]]})
    tags = {}
    for tool, _, _, _, _, preset, vanilla in TOOLS:
        write(os.path.join(DATA, "weapon_attributes", "tinker_" + tool + ".json"),
              {"parent": preset if ":" in preset else "bettercombat:" + preset})
        for tag in vanilla:
            tags.setdefault(tag, []).append(NS + ":tinker_" + tool)
    # (0.15.x) the ranged tools: a javelin fights with Better Combat's spear, tags let the pack's bow code (Kingdoms' archers) and
    # other mods see them; each only adds its items
    for tool, _, preset, vanilla, convention in RANGED:
        if preset:
            write(os.path.join(DATA, "weapon_attributes", "tinker_" + tool + ".json"), {"parent": preset})
        for tag in vanilla:
            add_to_tag(os.path.join(MC_DATA, "tags", "item", tag + ".json"), NS + ":tinker_" + tool)
        for tag in convention:
            add_to_tag(os.path.join(C_DATA, "tags", "item", tag + ".json"), NS + ":tinker_" + tool)
    for tag, items in tags.items():
        path = os.path.join(MC_DATA, "tags", "item", tag + ".json")
        old = json.load(open(path)) if os.path.exists(path) else {"values": []}
        # a tag keeps its order: the tools already in it stay where they are, new ones go on the end
        values = [v for v in old["values"] if ":tinker_" not in v or v in items] + [i for i in items if i not in old["values"]]
        write(path, {"values": values})


def lang():
    out = {}
    for mat, name, _ in MATERIALS:
        out["material.jaymospowers." + mat] = name
    for part, name, _, _, _ in PARTS:
        out["item.jaymospowers." + part] = name
        out["item.jaymospowers." + part + ".short"] = SHORT.get(part, name)
    for tool, name, *_ in TOOLS:
        out["item.jaymospowers.tinker_" + tool] = name
    for tool, name, *_ in RANGED:
        out["item.jaymospowers.tinker_" + tool] = name
    for trait, (name, desc) in TRAITS.items():
        out["trait.jaymospowers." + trait] = name
        out["trait.jaymospowers." + trait + ".desc"] = desc
    out.update(STAT_LANG)
    out.update(SMELTERY_LANG)
    for mid, name, _ in MOLTEN:
        out["molten.jaymospowers." + mid] = name
    for item, name, _ in INGOTS:
        out["item.jaymospowers." + item] = name
    for cast in CASTS:
        base = {"ingot": "Ingot", "nugget": "Nugget"}.get(cast) or next(p[1] for p in PARTS if p[0] == cast)
        out["item.jaymospowers." + cast + "_cast"] = base + " Cast"
    out.update(WEAPON_CAST_LANG)
    for mid, name, desc in MODIFIERS:
        out["modifier.jaymospowers." + mid] = name
        out["modifier.jaymospowers." + mid + ".desc"] = desc
    # other scripts add their own lines to this file (gen_steel, gen_smithing, the JEI ones): keep them, and the order
    path = os.path.join(ASSETS, "lang", "parts", "tinkering.json")
    old = json.load(open(path, encoding="utf-8")) if os.path.exists(path) else {}
    old.update(out)
    write(path, old)


def main():
    if len(sys.argv) != 2 or not os.path.isdir(os.path.join(sys.argv[1], "assets", "tconstruct")):
        sys.exit(__doc__)
    tcon = sys.argv[1]
    for old in (os.path.join(ASSETS, "textures", "item", "tinkering"), os.path.join(ASSETS, "models", "item", "tinkering")):
        shutil.rmtree(old, ignore_errors=True)
    tools(tcon)
    ranged_tools(tcon)
    fishing_rod(tcon)
    parts(tcon)
    stations(tcon)
    smeltery(tcon)
    smeltery_extras(tcon)
    data()
    smeltery_data()
    trades_data()
    vanilla_off()
    lang()
    shutil.rmtree(DERIVED, ignore_errors=True)


if __name__ == "__main__":
    main()
    # (0.9.0) the cleaver redrawn short, over Tinkers' great blade
    import gen_tinker_cleaver
    gen_tinker_cleaver.main()
    # the pike, from Mercenaries and Artificers' CC0 sprite in Tinkers' colours (after the swords it takes them from)
    import gen_tinker_pike
    gen_tinker_pike.main()
    # the lashing drawn on crude mattocks, swords and javelins (after the pickaxe's bindings it moves into place)
    import gen_crude_lashing
    gen_crude_lashing.main()
