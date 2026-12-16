"""Soulslike Weaponry's weapons, armour, materials, effects and enchantments for Powers (com.jaymospowers.soulslike): the
files that aren't code. Its places, bosses and blocks are Kingdoms' (kingdoms/tools/gen_soulslike.py).

Marium's Soulslike Weaponry by MariumBacchus is CC0 (see src/main/resources/licenses/soulslike-weaponry/NOTICE). From a
checkout of its source (github.com/mariumbacchus/Soulslike-Weaponry, the 1.21.1 Fabric branch) this copies the item
icons (cut to the Reason look's 32 shades, their shimmer frames kept) and writes their item definitions and models, the
blocks' textures, models and loot, and the lang lines (their names as Andy renamed them, Dec 15, their lore lines with
the same names) into lang/parts/soulslike.json. The weapons the old mod drew with GeckoLib keep their models, animations
and skins (item model type jaymospowers:souls_geo); each weapon gets its upgrade recipe (a Starforge Shard), and the
Kingdoms skill bar gets the spells for the weapons' keys (soulslike/SoulsBar). Rerunning gives the same files.

    python3 -I tools/gen_soulslike_powers.py <Soulslike-Weaponry checkout>
"""
import json
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymospowers")
DATA = os.path.join(RES, "data")
NS = "jaymospowers"
OLD = "soulsweapons"
ICON_SHADES = 32
BLOCK_SHADES = 64

# (their id, ours, its model: generated or handheld). Their textures are named as their ids unless TEXTURES says.
MATERIALS = (
    ("lord_soul_red", "sovereign_soul_red", "generated"), ("lord_soul_dark", "sovereign_soul_dark", "generated"),
    ("lord_soul_void", "sovereign_soul_void", "generated"), ("lord_soul_rose", "sovereign_soul_rose", "generated"),
    ("lord_soul_purple", "sovereign_soul_purple", "generated"), ("lord_soul_white", "sovereign_soul_white", "generated"),
    ("lord_soul_day_stalker", "sovereign_soul_day_stalker", "generated"),
    ("lord_soul_night_prowler", "sovereign_soul_night_prowler", "generated"),
    ("moonstone", "moonstone", "generated"), ("verglas", "verglas", "generated"), ("demon_heart", "demon_heart", "generated"),
    ("molten_demon_heart", "molten_demon_heart", "generated"), ("demon_chunk", "demonite_chunk", "generated"),
    ("crimson_ingot", "crimson_ingot", "generated"), ("soul_ingot", "soul_ingot", "generated"),
    ("silver_bullet", "infused_quicksilver_bullet", "generated"), ("iron_skull", "iron_skull", "generated"),
    ("twinkling_titanite", "starforge_shard", "generated"), ("blood_vial_recipe_page", "recipe_page", "generated"),
    ("withered_demon_heart", "withered_demon_heart", "generated"), ("arkenstone", "heartstone", "generated"),
    ("essence_of_eventide", "essence_of_eventide", "generated"), ("essence_of_luminescence", "essence_of_luminescence", "generated"),
    ("glass_vial", "glass_vial", "generated"),
    ("moonstone_shovel", "moonstone_shovel", "handheld"), ("moonstone_pickaxe", "moonstone_pickaxe", "handheld"),
    ("moonstone_axe", "moonstone_axe", "handheld"), ("moonstone_hoe", "moonstone_hoe", "handheld"),
)
# the weapons: (their id, ours). Their Blockbench models are copied, their skins go under textures/item/soulslike/.
WEAPONS = (("bluemoon_shortsword", "bluemoon_shortsword"), ("bluemoon_greatsword", "bluemoon_greatsword"),
           ("moonlight_shortsword", "lunar_shortsword"), ("moonlight_greatsword", "lunar_greatsword"),
           ("pure_moonlight_greatsword", "pure_moonlight_greatsword"))
# a weapon's look once it's full of essence (the jaymospowers:soul_charged component): ours, their model for it
CHARGED = {"bluemoon_greatsword": "bluemoon_greatsword_charged"}
# the weapons drawn with GeckoLib (item model type jaymospowers:souls_geo): ours -> their name, their texture, the
# animation it loops ("" for none), the particle its breaking shows; each is upgradable at the smithing table
GEO = {
    "ruinblade": ("darkin_blade", "darkin_blade_textures", "heartbeat", NS + ":item/crimson_ingot"),
    "daybringer": ("dawnbreaker", "dawnbreaker_texture", "", "minecraft:item/golden_sword"),
    "empowered_daybringer": ("empowered_dawnbreaker", "empowered_dawnbreaker", "", NS + ":item/sovereign_soul_day_stalker"),
    "soul_reaper": ("soul_reaper", "soul_reaper", "low_souls", NS + ":item/soul_ingot"),
    "forlorn_scythe": ("forlorn_scythe", "forlorn_scythe", "", "minecraft:item/netherite_scrap"),
    "nightfall": ("nightfall", "nightfall", "idle", "minecraft:block/iron_block"),
    "bloodletter": ("bloodthirster", "bloodthirster_textures", "", NS + ":item/crimson_ingot"),
    "bloodlust": ("bloodlust", "bloodlust", "idle", "minecraft:item/iron_ingot"),
}
# the night bosses' flat weapons (soulslike/DarkArms): ours -> theirs (the Draugr's night look is its own)
FLAT = {"withered_whimstaff": "withered_wabbajack", "draugr": "draugr"}
# the blades of blood, light and moon (soulslike/HolyArms) drawn flat or in Blockbench: ours -> their model, the component
# that switches the look ("" for none) and their model for that look
LOOKS = {"wraithbane": ("lich_bane", "", ""), "glimmerfang": ("sting", "souls_lit", "sting_active"),
         "hallowed_moon_sword": ("holy_moonlight_sword", "soul_charged", "holy_moonlight_sword_charged"),
         "hallowed_moon_greatsword": ("holy_moonlight_greatsword", "soul_charged", "holy_moonlight_greatsword_charged"),
         "sealing_sword": ("master_sword", "souls_lit", "master_sword_prime"), "heap_of_raw_iron": ("guts_sword", "", "")}
# the knightly arms (soulslike/KnightArms), flat or in Blockbench, made by their own recipes: ours -> theirs
KNIGHTS = {"chapel_hammer": "kirkhammer", "silver_sword": "silver_sword", "beastwardens_blade": "holy_greatsword", "furyblade": "rageblade",
           "duskedge": "nights_edge_item", "mistveil": "moonveil", "excalibur": "excalibur"}
# their tags in recipes -> our ingredient
TAG_SWAPS = {OLD + ":lord_soul": "#%s:sovereign_souls" % NS, OLD + ":dragonbane_material": "minecraft:netherite_ingot",
             "c:lost_soul": "jaymoskingdoms:lost_soul", "c:demon_hearts": "#%s:demon_hearts" % NS}
# the relic arms (soulslike/RelicArms): ours -> their model, the component that switches the look ("" for none) and their
# model for that look; made by their own recipes
RELICS = {"translucent_sword": ("translucent_sword", "souls_invisible", "translucent_sword_invisible"),
          "translucent_glaive": ("translucent_glaive", "souls_invisible", "translucent_glaive_invisible"),
          "translucent_double_greatsword": ("translucent_double_greatsword", "souls_invisible", "translucent_double_greatsword_invisible"),
          "hellforge_blade": ("crucible_sword", "", ""), "dragonbane": ("dragonbane", "", ""), "featherlight": ("featherlight", "", ""),
          "skofnung": ("skofnung", "souls_sharpened", "skofnung_prime"),
          "razor_of_ruin": ("mehrunes_razor", "", ""), "spinning_bonesaw": ("whirligig_sawblade", "using_item", "whirligig_sawblade_use"),
          "sword_of_the_nightlord": ("nightlords_sword", "", "")}
# their items in recipes that we don't have -> ours
ITEM_SWAPS = {"shard_of_uncertainty": "minecraft:echo_shard"}
# weapons that make their foes bleed (Powers' wounds: jaymospowers:rending)
RENDING = ("mistveil", "spinning_bonesaw", "bloodlust")
# their GeckoLib item renderer drew the model half a block in (GeoItemRenderer), which the item model's transformation does here
GEO_OFFSET = [1, 0, 0, 0.5, 0, 1, 0, 0.51, 0, 0, 1, 0.5, 0, 0, 0, 1]
# the Kingdoms skill bar's spells for the Soulslike weapons' keys (soulslike/SoulsBar): move, name, what it does
BAR_MOVES = (("souls_ability", "Soulslike Ability", "Your held Soulslike weapon's own ability, such as the Empowered Daybringer's Veil of Fire."),
             ("souls_switch", "Switch Form", "A Soulslike trick weapon in your hand switches to its other form."))


# their names as Andy renamed them (NAMES, Dec 15) or as we call them; the rest keep theirs
NAMES = {"sovereign_soul_red": "Sovereign Soul", "sovereign_soul_dark": "Sovereign Soul", "sovereign_soul_void": "Sovereign Soul",
         "sovereign_soul_rose": "Sovereign Soul", "sovereign_soul_purple": "Sovereign Soul", "sovereign_soul_white": "Sovereign Soul",
         "sovereign_soul_day_stalker": "Sovereign Soul", "sovereign_soul_night_prowler": "Sovereign Soul",
         "heartstone": "Heartstone", "starforge_shard": "Starforge Shard", "moonstone_compass": "Moonstone Compass",
         "verglas_block": "Verglas Block", "lunar_shortsword": "Lunar Shortsword", "lunar_greatsword": "Lunar Greatsword",
         "ruinblade": "Ruinblade", "daybringer": "Daybringer", "empowered_daybringer": "Empowered Daybringer",
         "withered_whimstaff": "Withered Whimstaff", "bloodletter": "Bloodletter", "wraithbane": "Wraithbane",
         "glimmerfang": "Glimmerfang", "hallowed_moon_sword": "Hallowed Moon Sword", "hallowed_moon_greatsword": "Hallowed Moon Greatsword",
         "sealing_sword": "Sealing Sword", "heap_of_raw_iron": "Heap of Raw Iron", "chapel_hammer": "Chapel Hammer",
         "beastwardens_blade": "Beastwarden's Blade", "furyblade": "Furyblade", "duskedge": "Duskedge", "mistveil": "Mistveil",
         "hellforge_blade": "Hellforge Blade", "razor_of_ruin": "Razor of Ruin", "spinning_bonesaw": "Spinning Bonesaw",
         "sword_of_the_nightlord": "Sword of the Nightlord"}
# words in their lore that name things we renamed
RENAMED_WORDS = (("Empowered Dawnbreaker", "Empowered Daybringer"), ("Dawnbreaker", "Daybringer"),
                 ("The Darkin Blade", "The Ruinblade"), ("Darkin Blade", "Ruinblade"), ("Arkenstone", "Heartstone"), ("Withered Wabbajack", "Withered Whimstaff"),
                 ("Bloodthirster", "Bloodletter"), ("Lich Bane", "Wraithbane"), ("Holy Moonlight Greatsword", "Hallowed Moon Greatsword"),
                 ("Holy Moonlight Sword", "Hallowed Moon Sword"), ("Master Sword", "Sealing Sword"), ("Kirkhammer", "Chapel Hammer"),
                 ("Ludwig's Holy Blade", "Beastwarden's Blade"), ("Guinsoo's Rageblade", "Furyblade"), ("Night's Edge", "Duskedge"), ("Moonveil", "Mistveil"), ("Crucible Sword", "Hellforge Blade"), ("Mehrunes' Razor", "Razor of Ruin"),
                 ("Whirligig Sawblade", "Spinning Bonesaw"), ("Lord Souls", "Sovereign Souls"), ("Lord Soul", "Sovereign Soul"),
                 ("Twinkling Titanite", "Starforge Shard"))
# lang lines that are ours, not theirs
OWN_LINES = {
    "itemGroup.jaymospowers.soulslike": "Soulslike Arms",
    "tooltip.jaymospowers.moonstone_compass.hint": "Use it to seek the nearest Champion's Graves (the Decaying Kingdom in the Nether)",
    "message.jaymospowers.moonstone_compass.found": "The needle settles: %s blocks away",
    "message.jaymospowers.moonstone_compass.none": "The needle wavers: nothing it seeks lies near",
    "tooltip.jaymospowers.blood_vial.hint": "Drink to heal; the empty vial is kept",
    "tooltip.jaymospowers.soulslike.moonlight_swing": "Swing: looses a small blade of moonlight (%s mana)",
    "tooltip.jaymospowers.soulslike.moonlight_charge": "Hold, then let go: looses %s great blade(s) of moonlight (%s mana)",
    "tooltip.jaymospowers.soulslike.essence": "Essence: %s of %s (strike to gather it; the great blade needs it full)",
    # (the shared pieces: SoulsWeapon, SoulsLevel, SoulsBar)
    "tooltip.jaymospowers.soulslike.upgrade": "Upgrade level %s of %s",
    "tooltip.jaymospowers.soulslike.ability_key": "Its ability: the skill bar's Soulslike Ability key",
    "tooltip.jaymospowers.soulslike.trick_key": "The skill bar's Switch Form key makes it the %s",
    "tooltip.jaymospowers.soulslike.ultra_heavy": "Ultra Heavy",
    "tooltip.jaymospowers.soulslike.ultra_heavy.1": "Breaks posture hard, and a shield it strikes stays down for 5 seconds",
    "tooltip.jaymospowers.soulslike.ultra_heavy.2": "A strike while under Strength quickens you (Haste II)",
    "tooltip.jaymospowers.soulslike.sword_leap": "Sword Leap",
    "tooltip.jaymospowers.soulslike.sword_leap.1": "Hold, then let go: leap forward, and your landing blasts the ground",
    "tooltip.jaymospowers.soulslike.sword_leap.2": "The further you fall, the wider and harder the blast; the fall itself spares you",
    "tooltip.jaymospowers.soulslike.sword_leap.3": "Let go early: the blast at once, where you stand",
    "tooltip.jaymospowers.soulslike.omnivamp": "Omnivamp",
    "tooltip.jaymospowers.soulslike.omnivamp.1": "Your strikes heal you, every few seconds",
    "tooltip.jaymospowers.soulslike.blazing_blade": "Blazing Blade",
    "tooltip.jaymospowers.soulslike.blazing_blade.1": "Strikes set foes alight",
    "tooltip.jaymospowers.soulslike.blazing_blade.2": "They burn longer with each upgrade level",
    "tooltip.jaymospowers.soulslike.retribution": "Meridia's Retribution",
    "tooltip.jaymospowers.soulslike.retribution.1": "Each strike on the undead builds up holy wrath in them",
    "tooltip.jaymospowers.soulslike.retribution.2": "An undead slain with it may burst, burning and striking the undead around",
    "tooltip.jaymospowers.soulslike.chaos_storm": "Chaos Storm",
    "tooltip.jaymospowers.soulslike.chaos_storm.1": "Hold, then let go: pillars of flame rise all around you (%s mana)",
    "tooltip.jaymospowers.soulslike.chaos_storm.2": "You are kept from burning a while",
    "tooltip.jaymospowers.soulslike.veil_of_fire": "Veil of Fire",
    "tooltip.jaymospowers.soulslike.veil_of_fire.1": "Ability key: holy fire bursts from you (%s mana)",
    "tooltip.jaymospowers.soulslike.veil_of_fire.2": "Then a veil of fire burns everything at arm's reach",
    "tooltip.jaymospowers.soulslike.veil_of_fire.3": "It lasts longer and burns hotter with each upgrade level",
    "tooltip.jaymospowers.soulslike.souls": "Souls: %s",
    "tooltip.jaymospowers.soulslike.soul_harvest": "Soul Harvest",
    "tooltip.jaymospowers.soulslike.soul_harvest.1": "Each kill gathers a soul; a boss gives fifty",
    "tooltip.jaymospowers.soulslike.soul_release": "Soul Release",
    "tooltip.jaymospowers.soulslike.soul_release.1": "Use: spend souls to raise the strongest soul you can afford, as your ally (3, 10 or 30 souls)",
    "tooltip.jaymospowers.soulslike.soul_release.2": "Sneak to raise the one below; the more souls held, the stronger it rises",
    "tooltip.jaymospowers.soulslike.soul_gather": "Soul Gathering",
    "tooltip.jaymospowers.soulslike.soul_gather.1": "Ability key: your summons nearby return, and their souls with them",
    "tooltip.jaymospowers.soulslike.soul_release_wither": "Withering Release",
    "tooltip.jaymospowers.soulslike.soul_release_wither.1": "Use: a soul flies as a wither skull (1 soul, %s mana)",
    "tooltip.jaymospowers.soulslike.soul_release_wither.2": "Every third is charged",
    "tooltip.jaymospowers.soulslike.soul_release_wither.3": "The next one sets the last one off, if it still flies",
    "tooltip.jaymospowers.soulslike.obliterate": "Obliterate",
    "tooltip.jaymospowers.soulslike.obliterate.1": "Hold, then let go: the hammer falls ahead of you, hurling up all it strikes",
    "tooltip.jaymospowers.soulslike.unbreakable": "Unbreakable",
    "tooltip.jaymospowers.soulslike.unbreakable.1": "Ability key: Absorption III and Resistance for ten seconds",
    "tooltip.jaymospowers.soulslike.remnants": "Remnants",
    "tooltip.jaymospowers.soulslike.remnants.1": "An undead you slay may rise again as a Remnant fighting for you",
    "tooltip.jaymospowers.soulslike.whimsy": "Whimsy",
    "tooltip.jaymospowers.soulslike.whimsy.1": "Use: looses something at random, from an arrow to a charged wither skull (%s mana)",
    "tooltip.jaymospowers.soulslike.whimsy.2": "Luck, and each upgrade level, tip it toward the better",
    "tooltip.jaymospowers.soulslike.draugr": "Night Wakes It",
    "tooltip.jaymospowers.soulslike.draugr.1": "At night under the sky it strikes for ten more",
    "tooltip.jaymospowers.soulslike.life_steal": "Life Steal",
    "tooltip.jaymospowers.soulslike.life_steal.1": "A strike heals you, every few seconds",
    "tooltip.jaymospowers.soulslike.overheal": "Overheal",
    "tooltip.jaymospowers.soulslike.overheal.1": "At full health that strike shields you with Absorption instead",
    "tooltip.jaymospowers.soulslike.spellblade": "Spellblade",
    "tooltip.jaymospowers.soulslike.spellblade.1": "Each strike adds magic damage (half on players)",
    "tooltip.jaymospowers.soulslike.echo": "Echo",
    "tooltip.jaymospowers.soulslike.echo.1": "A strike marks the foe; when the mark fades, part of all it took meanwhile strikes it again",
    "tooltip.jaymospowers.soulslike.echo.2": "Once every few seconds",
    "tooltip.jaymospowers.soulslike.spiders_bane": "Bane of Spiders",
    "tooltip.jaymospowers.soulslike.spiders_bane.1": "Strikes harder on spiders, bees and other arthropods",
    "tooltip.jaymospowers.soulslike.luminate": "Luminate",
    "tooltip.jaymospowers.soulslike.luminate.1": "The blade glows blue when monsters are within sixteen blocks",
    "tooltip.jaymospowers.soulslike.righteous": "Righteous",
    "tooltip.jaymospowers.soulslike.righteous.1": "Strikes harder on the undead",
    "tooltip.jaymospowers.soulslike.moon_essence": "Moon Essence",
    "tooltip.jaymospowers.soulslike.moon_essence.1": "Strikes gather essence; the fuller the blade, the harder it strikes (up to two more)",
    "tooltip.jaymospowers.soulslike.moonfall": "Moonfall",
    "tooltip.jaymospowers.soulslike.moonfall.1": "Hold, then let go, once full of essence: moonlight crashes down ahead (%s mana)",
    "tooltip.jaymospowers.soulslike.moonfall.2": "Pillars of moonlight erupt in a line beyond it; the essence is spent",
    "tooltip.jaymospowers.soulslike.skyward_strikes": "Skyward Strikes",
    "tooltip.jaymospowers.soulslike.skyward_strikes.1": "At full health, each swing looses a blade of moonlight (%s mana each)",
    "tooltip.jaymospowers.soulslike.skyward_strikes.2": "More blades with upgrade levels; at the top level even when hurt",
    "tooltip.jaymospowers.soulslike.dragons_scourge": "Dragon's Scourge",
    "tooltip.jaymospowers.soulslike.dragons_scourge.1": "Strikes harder on the Ender Dragon",
    "tooltip.jaymospowers.soulslike.rage": "Rage",
    "tooltip.jaymospowers.soulslike.rage.1": "Ability key: Strength for ten seconds",
    "tooltip.jaymospowers.soulslike.fury": "Fury",
    "tooltip.jaymospowers.soulslike.fury.1": "Each strike quickens you a step more (Haste), up to Haste IV",
    "tooltip.jaymospowers.soulslike.soul_of_cinder": "Soul of Cinder",
    "tooltip.jaymospowers.soulslike.soul_of_cinder.1": "In hand while you burn, it strengthens you",
    "tooltip.jaymospowers.soulslike.tainted_edge": "Tainted Edge",
    "tooltip.jaymospowers.soulslike.tainted_edge.1": "Each strike blights the foe deeper: their armour shields them less",
    "tooltip.jaymospowers.soulslike.tainted_edge.2": "Blighted deep enough, a player's armour decays",
    "tooltip.jaymospowers.soulslike.edge_of_night": "Edge of Night",
    "tooltip.jaymospowers.soulslike.edge_of_night.1": "Hold, then let go: blades of night rise in a line ahead (%s mana)",
    "tooltip.jaymospowers.soulslike.edge_of_night.2": "Ability key: a ring of them rises round you instead",
    "tooltip.jaymospowers.soulslike.bleed": "Bleed",
    "tooltip.jaymospowers.soulslike.bleed.1": "Its cuts bleed",
    "tooltip.jaymospowers.soulslike.moonveil": "Moonveil",
    "tooltip.jaymospowers.soulslike.moonveil.1": "Hold, then let go: a wave of moonlight flies flat ahead (%s mana)",
    "tooltip.jaymospowers.soulslike.moonveil.2": "Sneak as you let go: a tall wave that flies further and strikes harder",
    "tooltip.jaymospowers.soulslike.life_guard": "Life Guard",
    "tooltip.jaymospowers.soulslike.life_guard.1": "In hand, it takes part of each blow on itself, in wear",
    "tooltip.jaymospowers.soulslike.life_guard.2": "A blow that would kill you may be thrown back in a burst instead",
    "tooltip.jaymospowers.soulslike.sonic_boom": "Sonic Boom",
    "tooltip.jaymospowers.soulslike.sonic_boom.1": "Hold, then let go: a warden's boom strikes your foe or the nearest one (%s mana)",
    "tooltip.jaymospowers.soulslike.lightbringer": "Lightbringer",
    "tooltip.jaymospowers.soulslike.lightbringer.1": "In hand, darkness and blindness fall away, and you are quickened and strengthened",
    "tooltip.jaymospowers.soulslike.translucent": "Translucent",
    "tooltip.jaymospowers.soulslike.translucent.1": "Use: the blade fades from sight, or comes back",
    "tooltip.jaymospowers.soulslike.doom": "Doom",
    "tooltip.jaymospowers.soulslike.doom.1": "Its first strike after a rest strikes for twenty-one more",
    "tooltip.jaymospowers.soulslike.doom.2": "Then it rests a while, far less in the Nether",
    "tooltip.jaymospowers.soulslike.chain_lightning": "Chain Lightning",
    "tooltip.jaymospowers.soulslike.chain_lightning.1": "A strike leaps as lightning to the foes around",
    "tooltip.jaymospowers.soulslike.featherlight": "Featherlight",
    "tooltip.jaymospowers.soulslike.featherlight.1": "As heavy as a greatsword in a foe's guard, yet it swings like a sword",
    "tooltip.jaymospowers.soulslike.no_healing": "Wounds That Linger",
    "tooltip.jaymospowers.soulslike.no_healing.1": "A foe it strikes can't heal for a while",
    "tooltip.jaymospowers.soulslike.sharpened": "Sharpened",
    "tooltip.jaymospowers.soulslike.sharpened.1": "Use Skofnung's stone with the sword in your other hand to hone it",
    "tooltip.jaymospowers.soulslike.sharpened.2": "Honed, its next sixteen strikes hit harder and bleed",
    "tooltip.jaymospowers.soulslike.ruin": "Ruin",
    "tooltip.jaymospowers.soulslike.ruin.1": "A strike may cut deep for the health the foe has already lost",
    "tooltip.jaymospowers.soulslike.ruin.2": "Rarely, it slays outright; never a boss or a player",
    "tooltip.jaymospowers.soulslike.sawblade": "Sawblade",
    "tooltip.jaymospowers.soulslike.sawblade.1": "Hold: the blade spins, cutting all ahead and making them bleed",
    "tooltip.jaymospowers.soulslike.blood_rite": "Blood Rite",
    "tooltip.jaymospowers.soulslike.blood_rite.1": "Ability key: cut yourself for Strength II",
    "tooltip.jaymospowers.soulslike.nightlord": "The Nightlord's Curse",
    "tooltip.jaymospowers.soulslike.nightlord.1": "Each strike lays an affliction at random, from poison and frost to lightning",
    "tooltip.jaymospowers.soulslike.nightlord.2": "It strikes harder on a foe already afflicted",
    "tooltip.jaymospowers.skofnung_stone.hint": "Use: hones Skofnung in your other hand; else cleanses you of harmful effects",
}


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


def copy(src, dst):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)


def few(path, shades):
    """Cuts a picture down to `shades` colours (its see-through pixels kept), in place (as gen_soulslike.py does)."""
    from PIL import Image
    with Image.open(path) as im:
        rgba = im.convert("RGBA")
    alpha = rgba.getchannel("A").point(lambda v: 255 if v >= 128 else 0)
    cut = rgba.convert("RGB").quantize(shades, method=Image.Quantize.MEDIANCUT).convert("RGBA")
    cut.putalpha(alpha)
    cut.save(path)


def icon(a, theirs, ours, shades=ICON_SHADES, kind="item"):
    """Copies their texture `theirs` (and its animation, if any) to ours, cut to `shades`."""
    for ext in (".png", ".png.mcmeta"):
        src = os.path.join(a, "textures", kind, theirs + ext)
        if os.path.exists(src):
            copy(src, os.path.join(ASSETS, "textures", kind, ours + ext))
    few(os.path.join(ASSETS, "textures", kind, ours + ".png"), shades)


def item_model(ours, parent, layers):
    write(os.path.join(ASSETS, "models", "item", ours + ".json"),
          {"parent": "minecraft:item/" + parent, "textures": {"layer%d" % i: l for i, l in enumerate(layers)}})
    write(os.path.join(ASSETS, "items", ours + ".json"), {"model": {"type": "minecraft:model", "model": "%s:item/%s" % (NS, ours)}})


def materials(a):
    for theirs, ours, parent in MATERIALS:
        icon(a, theirs, ours)
        item_model(ours, parent, ["%s:item/%s" % (NS, ours)])
    # the blood vial: their blood over the glass vial
    icon(a, "blood_vial_overlay", "blood_vial")
    item_model("blood_vial", "generated", ["%s:item/blood_vial" % NS, "%s:item/glass_vial" % NS])
    # the Moonstone Compass: their 32 needle frames, turned by the lodestone pointer as a compass's are
    for i in range(32):
        icon(a, "boss_compass_%02d" % i, "moonstone_compass_%02d" % i)
        write(os.path.join(ASSETS, "models", "item", "moonstone_compass_%02d.json" % i),
              {"parent": "minecraft:item/generated", "textures": {"layer0": "%s:item/moonstone_compass_%02d" % (NS, i)}})
    frame = lambda i: {"type": "minecraft:model", "model": "%s:item/moonstone_compass_%02d" % (NS, i % 32)}
    entries = [{"threshold": 0.0, "model": frame(16)}] + [{"threshold": i - 0.5, "model": frame(16 + i)} for i in range(1, 33)]
    write(os.path.join(ASSETS, "items", "moonstone_compass.json"), {"model": {
        "type": "minecraft:range_dispatch", "property": "minecraft:compass", "target": "lodestone", "scale": 32.0, "entries": entries}})
    # the Verglas Block: a clear shell round a frosted heart, as theirs
    for part in ("verglas_block_inner", "verglas_block_outer"):
        icon(a, part, part, BLOCK_SHADES, "block")
    write(os.path.join(ASSETS, "models", "block", "verglas_block.json"), {
        "parent": "minecraft:block/block",
        "textures": {"particle": "%s:block/verglas_block_inner" % NS, "outer": "%s:block/verglas_block_outer" % NS},
        "elements": [
            {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {d: {"texture": "#outer", "cullface": d}
                                                              for d in ("down", "up", "north", "south", "west", "east")}},
            {"from": [1, 1, 1], "to": [15, 15, 15], "faces": {d: {"uv": [1, 1, 15, 15], "texture": "#particle"}
                                                              for d in ("down", "up", "north", "south", "west", "east")}}]})
    write(os.path.join(ASSETS, "blockstates", "verglas_block.json"), {"variants": {"": {"model": "%s:block/verglas_block" % NS}}})
    write(os.path.join(ASSETS, "items", "verglas_block.json"), {"model": {"type": "minecraft:model", "model": "%s:block/verglas_block" % NS}})
    write(os.path.join(DATA, NS, "loot_table", "blocks", "verglas_block.json"), {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "%s:verglas_block" % NS}],
                   "conditions": [{"condition": "minecraft:survives_explosion"}]}],
        "random_sequence": "%s:blocks/verglas_block" % NS})


def rename(text):
    for old, new in RENAMED_WORDS:
        text = text.replace(old, new)
    return text


def lang(a):
    with open(os.path.join(a, "lang", "en_us.json"), encoding="utf-8") as f:
        theirs = json.load(f)
    path = os.path.join(ASSETS, "lang", "parts", "soulslike.json")
    ours = {}
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            ours = json.load(f)
    pairs = [(t, o) for t, o, _ in MATERIALS] + [("blood_vial", "blood_vial"), ("boss_compass", "moonstone_compass")] + list(WEAPONS) + [
        (g[0], o) for o, g in GEO.items()] + [(t, o) for o, t in FLAT.items()] + [(g[0], o) for o, g in LOOKS.items()] + [
        (t, o) for o, t in KNIGHTS.items()] + [(g[0], o) for o, g in RELICS.items()] + [("skofnung_stone", "skofnung_stone")]
    for t, o in pairs:
        ours["item.%s.%s" % (NS, o)] = NAMES.get(o) or rename(theirs["item.%s.%s" % (OLD, t)])
        n = 1
        while "tooltip.%s.%s.part_%d" % (OLD, t, n) in theirs:
            ours["tooltip.%s.%s.part_%d" % (NS, o, n)] = rename(theirs["tooltip.%s.%s.part_%d" % (OLD, t, n)])
            n += 1
    ours["block.%s.verglas_block" % NS] = NAMES["verglas_block"]
    ours.update(OWN_LINES)
    write(path, dict(sorted(ours.items())))


def tag(path, add):
    """Puts `add` into a tag file (each kept if it's there already), leaving the file's own layout as it is."""
    if not os.path.exists(path):
        write(path, {"values": list(add)})
        return
    with open(path, encoding="utf-8") as f:
        text = f.read()
    data = json.loads(text)
    have = data["values"]
    if not have:
        data["values"] = list(add)
        write(path, data)
        return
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


def ours_ids(*ids):
    return ["%s:%s" % (NS, i) for i in ids]


def kingdoms(i):
    """A Kingdoms item in a tag Powers ships: left out when Kingdoms isn't there."""
    return {"id": "jaymoskingdoms:" + i, "required": False}


SOULS = ("red", "dark", "void", "rose", "purple", "white", "day_stalker", "night_prowler")
# what each Kingdoms boss drops of ours (their EntityRegistry.registerBossDrops; their weapons and armour come with those PRs)
BOSS_DROPS = {
    "decaying_king": ("sovereign_soul_red", "withered_demon_heart", "ruinblade"),
    "chaos_monarch": ("sovereign_soul_void", "minecraft:netherite_upgrade_smithing_template", "recipe_page", "withered_whimstaff"),
    "day_stalker": ("sovereign_soul_day_stalker", "daybringer"),
    "fallen_icon": ("sovereign_soul_white", "essence_of_luminescence", "moonstone", "lunar_greatsword"),
    "night_prowler": ("sovereign_soul_night_prowler", "soul_reaper", "forlorn_scythe"),
    "returning_knight": ("sovereign_soul_rose", "heartstone", "soul_ingot", "nightfall"),
    "old_champion": ("draugr",),
    "frenzied_shade": ("sovereign_soul_dark", "essence_of_eventide"),
}
MOB_DROPS = {"rime_giant": ("soul_ingot",), "remnant": ("soul_ingot",), "withered_demon": ("demon_heart",)}
SUMMONS = {"fallen_icon": ("essence_of_eventide",), "decaying_king": ("demonite_chunk", "withered_demon_heart"), "old_champion": ("draugr",)}


def ids(names):
    return [n if ":" in n else "%s:%s" % (NS, n) for n in names]


def shaped(name, pattern, key, result, count=1, category="misc", needs=()):
    r = {"type": "minecraft:crafting_shaped", "category": category, "pattern": list(pattern), "key": key,
         "result": {"id": result, "count": count}}
    recipe(name, r, needs)


def shapeless(name, ingredients, result, count=1, category="misc", needs=()):
    recipe(name, {"type": "minecraft:crafting_shapeless", "category": category, "ingredients": list(ingredients),
                  "result": {"id": result, "count": count}}, needs)


def smelting(name, ingredient, result, xp, time=200, needs=()):
    recipe(name, {"type": "minecraft:smelting", "category": "misc", "cookingtime": time, "experience": xp,
                  "ingredient": ingredient, "result": {"id": result}}, needs)


def recipe(name, r, needs):
    if needs:
        r = {"fabric:load_conditions": [{"condition": "fabric:registry_contains", "registry": "minecraft:item",
                                         "values": list(needs)}], **r}
    write(os.path.join(DATA, NS, "recipe", "soulslike", name + ".json"), r)


def recipes():
    """Their ItemRecipes and BlockRecipes, for the materials, the moonstone tools and the Kingdoms blocks made of them."""
    lost, kmoon = "jaymoskingdoms:lost_soul", "jaymoskingdoms:moonstone_block"
    m, v = NS + ":moonstone", NS + ":verglas"
    shaped("soul_ingot", (" # ", "#C#", " # "), {"#": lost, "C": "minecraft:iron_ingot"}, NS + ":soul_ingot", needs=(lost,))
    tools = {"axe": ("##", "#i", " /"), "hoe": ("##", " i", " /"), "pickaxe": ("###", " i ", " / "), "shovel": ("#", "i", "/")}
    for tool, pattern in tools.items():
        shaped("moonstone_" + tool, pattern, {"#": m, "i": v, "/": "minecraft:stick"}, NS + ":moonstone_" + tool,
               category="equipment")
    shaped("moonstone_compass", ("###", "#C#", "###"), {"#": m, "C": "minecraft:compass"}, NS + ":moonstone_compass",
           category="equipment")
    shapeless("demonite_chunk", [NS + ":molten_demon_heart"] * 4, NS + ":demonite_chunk")
    shaped("moonstone_block", ("###", "###", "###"), {"#": m}, kmoon, needs=(kmoon,))
    shapeless("moonstone_from_block", [kmoon], m, count=9, needs=(kmoon,))
    shaped("verglas_block", ("###", "###", "###"), {"#": v}, NS + ":verglas_block")
    shapeless("verglas_from_block", [NS + ":verglas_block"], v, count=9)
    shaped("glass_vial", ("# #", "# #", " # "), {"#": "minecraft:glass"}, NS + ":glass_vial", count=5)
    shapeless("paper_from_recipe_page", [NS + ":recipe_page"], "minecraft:paper")
    shaped("starforge_shard", (" #V", "#S#", "V# "), {"#": m, "S": "#%s:sovereign_souls" % NS, "V": v}, NS + ":starforge_shard")
    shaped("iron_skull", ("XIX", "IYI", "XIX"), {"X": "minecraft:iron_ingot", "I": "minecraft:bone", "Y": lost},
           NS + ":iron_skull", needs=(lost,))
    smelting("crimson_ingot", NS + ":demonite_chunk", NS + ":crimson_ingot", 0.1)
    smelting("molten_demon_heart", "#%s:demon_hearts" % NS, NS + ":molten_demon_heart", 0.1)
    smelting("netherite_from_withered_demon_heart", NS + ":withered_demon_heart", "minecraft:netherite_ingot", 10.0, 500)
    smelting("lost_soul_from_soul_sand", "minecraft:soul_sand", lost, 0.1, needs=(lost,))
    altar, crimson = "jaymoskingdoms:old_moon_altar", "jaymoskingdoms:crimson_obsidian"
    shaped("old_moon_altar", (" # ", "DOD", "OOO"), {"#": NS + ":iron_skull", "D": m, "O": "minecraft:obsidian"}, altar,
           needs=(altar,))
    shapeless("crimson_obsidian", [NS + ":crimson_ingot", "minecraft:obsidian"], crimson, needs=(crimson,))


def model3d(a, theirs, ours, parent=None):
    """Copies their Blockbench model `theirs` as ours, its skins under textures/item/soulslike/ (cut to 32 shades); a model
    built on another of theirs is built on `parent` instead."""
    with open(os.path.join(a, "models", "item", theirs + ".json"), encoding="utf-8") as f:
        model = json.load(f)
    if model.get("parent", "").startswith(OLD + ":"):
        model["parent"] = parent
    for k in ("credit", "overrides", "groups"):
        model.pop(k, None)
    textures = {}
    for key, ref in model.get("textures", {}).items():
        name = ref.split("/")[-1]
        textures[key] = "%s:item/soulslike/%s" % (NS, name)
        if not os.path.exists(os.path.join(ASSETS, "textures", "item", "soulslike", name + ".png")):
            icon(a, name, os.path.join("soulslike", name))
    model["textures"] = textures
    write(os.path.join(ASSETS, "models", "item", ours + ".json"), model)


def weapons(a):
    for theirs, ours in WEAPONS:
        model3d(a, theirs, ours)
        plain = {"type": "minecraft:model", "model": "%s:item/%s" % (NS, ours)}
        if ours in CHARGED:
            model3d(a, CHARGED[ours], ours + "_charged", NS + ":item/" + ours)
            plain = {"type": "minecraft:condition", "property": "minecraft:has_component", "component": NS + ":soul_charged",
                     "on_true": {"type": "minecraft:model", "model": "%s:item/%s_charged" % (NS, ours)}, "on_false": plain}
        write(os.path.join(ASSETS, "items", ours + ".json"), {"model": plain})
    m = NS + ":moonstone"
    shaped("bluemoon_shortsword", (" # ", " # ", " X "), {"#": m, "X": "#c:rods/wooden"}, NS + ":bluemoon_shortsword", category="equipment")
    shaped("bluemoon_greatsword", (" # ", "###", "#X#"), {"#": m, "X": "#c:rods/wooden"}, NS + ":bluemoon_greatsword", category="equipment")
    for base, result in (("bluemoon_shortsword", "lunar_shortsword"), ("bluemoon_greatsword", "lunar_greatsword")):
        recipe(result, {"type": "minecraft:smithing_transform", "template": "minecraft:netherite_upgrade_smithing_template",
                        "base": NS + ":" + base, "addition": "#%s:sovereign_souls" % NS, "result": {"id": NS + ":" + result}}, ())
    write(os.path.join(DATA, NS, "tags", "item", "upgradable_moonlight_swords.json"), {"values": ours_ids("lunar_greatsword", "lunar_shortsword")})
    recipe("pure_moonlight_greatsword", {"type": "minecraft:smithing_transform", "template": "minecraft:netherite_upgrade_smithing_template",
                                         "base": "#%s:upgradable_moonlight_swords" % NS, "addition": NS + ":essence_of_luminescence",
                                         "result": {"id": NS + ":pure_moonlight_greatsword"}}, ())
    vt = os.path.join(DATA, "minecraft", "tags", "item")
    tag(os.path.join(vt, "swords.json"), ours_ids(*(o for _, o in WEAPONS)))


def geo_weapons(a):
    """The GeckoLib weapons: their model, animations and skin under geckolib/ and textures/entity/ as souls_<ours>, a base
    model with their placements in each view, and the item definition that draws them (souls_geo)."""
    for ours, (theirs, skin, animation, particle) in GEO.items():
        geckolib = os.path.join(ASSETS, "geckolib")
        copy(os.path.join(a, "geo", theirs + ".geo.json"), os.path.join(geckolib, "models", "entity", "souls_" + ours + ".geo.json"))
        anim = os.path.join(a, "animations", theirs + ".animation.json")
        if os.path.exists(anim):
            copy(anim, os.path.join(geckolib, "animations", "entity", "souls_" + ours + ".animation.json"))
        else:
            write(os.path.join(geckolib, "animations", "entity", "souls_" + ours + ".animation.json"), {"format_version": "1.8.0", "animations": {}})
        copy(os.path.join(a, "textures", "item", skin + ".png"), os.path.join(ASSETS, "textures", "entity", "souls_" + ours + ".png"))
        with open(os.path.join(a, "models", "item", theirs + ".json"), encoding="utf-8") as f:
            display = json.load(f)["display"]
        write(os.path.join(ASSETS, "models", "item", ours + ".json"), {"gui_light": "front", "textures": {"particle": particle},
                                                                      "display": display})
        model = {"type": NS + ":souls_geo", "geo": ours, "base": "%s:item/%s" % (NS, ours), "transformation": GEO_OFFSET}
        if animation:
            model["animation"] = animation
        write(os.path.join(ASSETS, "items", ours + ".json"), {"model": model})
    for ours, theirs in FLAT.items():
        if ours == "draugr":
            for look, skin in (("draugr", "draugr_normal"), ("draugr_night", "draugr_night")):
                icon(a, skin, look)
                write(os.path.join(ASSETS, "models", "item", look + ".json"), {"parent": "minecraft:item/handheld",
                                                                             "textures": {"layer0": "%s:item/%s" % (NS, look)}})
            write(os.path.join(ASSETS, "items", "draugr.json"), {"model": {
                "type": "minecraft:condition", "property": "minecraft:has_component", "component": NS + ":draugr_night",
                "on_true": {"type": "minecraft:model", "model": NS + ":item/draugr_night"},
                "on_false": {"type": "minecraft:model", "model": NS + ":item/draugr"}}})
        else:
            model3d(a, theirs, ours)
            write(os.path.join(ASSETS, "items", ours + ".json"), {"model": {"type": "minecraft:model", "model": "%s:item/%s" % (NS, ours)}})
    s = NS + ":sovereign_souls"
    lost = "jaymoskingdoms:lost_soul"
    shaped("soul_reaper", ("ii", "S/", "/ "), {"/": "#c:rods/wooden", "S": "#" + s, "i": NS + ":soul_ingot"}, NS + ":soul_reaper",
           category="equipment")
    shaped("forlorn_scythe", ("ii", "S/", "/ "), {"/": "#c:rods/wooden", "S": "#" + s, "i": "minecraft:netherite_scrap"},
           NS + ":forlorn_scythe", category="equipment")
    shaped("nightfall", ("YYY", "XSX", " # "), {"#": NS + ":soul_ingot", "S": "#" + s, "X": lost, "Y": "minecraft:iron_block"},
           NS + ":nightfall", category="equipment", needs=(lost,))
    shaped("withered_whimstaff", ("X", "#", "#"), {"#": NS + ":crimson_ingot", "X": "minecraft:wither_skeleton_skull"},
           NS + ":withered_whimstaff", category="equipment")
    recipe("draugr", {"type": "minecraft:smithing_transform", "template": "minecraft:netherite_upgrade_smithing_template",
                      "base": "minecraft:iron_sword", "addition": NS + ":essence_of_eventide", "result": {"id": NS + ":draugr"}}, ())
    write(os.path.join(DATA, NS, "tags", "item", "lost_soul_tool_materials.json"), {"values": [kingdoms("lost_soul")]})
    write(os.path.join(DATA, NS, "tags", "item", "iron_block_tool_materials.json"), {"values": ["minecraft:iron_block"]})
    recipe("daybringer", {"type": "minecraft:smithing_transform", "template": "minecraft:netherite_upgrade_smithing_template",
                          "base": "minecraft:golden_sword", "addition": "#" + s, "result": {"id": NS + ":daybringer"}}, ())
    recipe("empowered_daybringer", {"type": "minecraft:smithing_transform", "template": "minecraft:netherite_upgrade_smithing_template",
                                    "base": NS + ":daybringer", "addition": NS + ":sovereign_soul_day_stalker",
                                    "result": {"id": NS + ":empowered_daybringer"}}, ())
    vt = os.path.join(DATA, "minecraft", "tags", "item")
    tag(os.path.join(vt, "swords.json"), ours_ids(*(list(GEO) + list(FLAT))))
    write(os.path.join(DATA, NS, "tags", "item", "crimson_tool_materials.json"), {"values": ours_ids("crimson_ingot")})


def looks(a):
    """The blades of blood, light and moon: their models (and lit or charged looks), recipes and tags."""
    for ours, (theirs, component, lit) in LOOKS.items():
        model3d(a, theirs, ours)
        plain = {"type": "minecraft:model", "model": "%s:item/%s" % (NS, ours)}
        if component:
            model3d(a, lit, ours + "_lit", NS + ":item/" + ours)
            plain = {"type": "minecraft:condition", "property": "minecraft:has_component", "component": NS + ":" + component,
                     "on_true": {"type": "minecraft:model", "model": "%s:item/%s_lit" % (NS, ours)}, "on_false": plain}
        write(os.path.join(ASSETS, "items", ours + ".json"), {"model": plain})
    s = "#%s:sovereign_souls" % NS
    rods = "#c:rods/wooden"
    shaped("bloodletter", ("iSi", "iSi", " / "), {"/": rods, "S": NS + ":crimson_ingot", "i": "minecraft:iron_ingot"}, NS + ":bloodletter",
           category="equipment")
    shaped("wraithbane", ("  /", " gS", "Fg "), {"/": "minecraft:blaze_rod", "F": "minecraft:copper_ingot", "S": s, "g": "minecraft:diamond"},
           NS + ":wraithbane", category="equipment")
    shaped("glimmerfang", ("#", "#", "X"), {"#": NS + ":verglas", "X": rods}, NS + ":glimmerfang", category="equipment")
    shaped("heap_of_raw_iron", (" # ", "###", "#X#"), {"#": "minecraft:iron_block", "X": rods}, NS + ":heap_of_raw_iron", category="equipment")
    for base, result in ((NS + ":bloodletter", "ruinblade"), (NS + ":glimmerfang", "hallowed_moon_sword"), ("minecraft:diamond_sword", "sealing_sword")):
        recipe(result, {"type": "minecraft:smithing_transform", "template": "minecraft:netherite_upgrade_smithing_template",
                        "base": base, "addition": s, "result": {"id": NS + ":" + result}}, ())
    vt = os.path.join(DATA, "minecraft", "tags", "item")
    tag(os.path.join(vt, "swords.json"), ours_ids(*LOOKS))


def their_ids():
    """Their item ids -> ours, for their own recipes."""
    out = {t: o for t, o, _ in MATERIALS}
    out.update({t: o for t, o in WEAPONS})
    for group in (GEO, LOOKS, RELICS):
        out.update({g[0]: o for o, g in group.items()})
    for group in (FLAT, KNIGHTS):
        out.update({t: o for o, t in group.items()})
    out.update({"lord_soul_" + s: "sovereign_soul_" + s for s in SOULS})
    return out


def their_recipe(a, theirs, ours):
    """Their crafting recipe for `theirs`, made ours: their items and the lord_soul tag renamed (an id we lack fails)."""
    path = os.path.join(a, "..", "..", "..", "generated", "data", OLD, "recipe", theirs + ".json")
    with open(path, encoding="utf-8") as f:
        r = json.load(f)
    names = their_ids()

    needs = []

    def ingredient(i):
        if "tag" in i:
            out = TAG_SWAPS.get(i["tag"], "#" + i["tag"])
        else:
            ns, name = i["item"].split(":")
            out = i["item"] if ns != OLD else ITEM_SWAPS.get(name) or NS + ":" + names[name]
        if out.startswith("jaymoskingdoms:"):
            needs.append(out)
        return out
    if r["type"] == "minecraft:crafting_shaped":
        key = {k: ingredient(v) for k, v in r["key"].items()}
        shaped(ours, r["pattern"], key, NS + ":" + ours, category=r.get("category", "misc"), needs=tuple(needs))
    else:
        r = {"type": r["type"], "template": ingredient(r["template"]), "base": ingredient(r["base"]),
             "addition": ingredient(r["addition"]), "result": {"id": NS + ":" + ours}}
        recipe(ours, r, tuple(needs))


def knights(a):
    """The knightly arms: their models, their recipes (the Silver Sword is only a trick form), tags."""
    for ours, theirs in KNIGHTS.items():
        model3d(a, theirs, ours)
        write(os.path.join(ASSETS, "items", ours + ".json"), {"model": {"type": "minecraft:model", "model": "%s:item/%s" % (NS, ours)}})
        if ours != "silver_sword":
            their_recipe(a, theirs, ours)
    write(os.path.join(DATA, NS, "tags", "item", "echo_shard_tool_materials.json"), {"values": ["minecraft:echo_shard"]})
    vt = os.path.join(DATA, "minecraft", "tags", "item")
    tag(os.path.join(vt, "swords.json"), ours_ids(*KNIGHTS))
    tag(os.path.join(DATA, NS, "tags", "item", "rending.json"), ours_ids(*RENDING))


def relics(a):
    """The relic arms: their models (and hidden or sharpened looks), their recipes, tags; and Skofnung's stone."""
    for ours, (theirs, component, alt) in RELICS.items():
        model3d(a, theirs, ours)
        plain = {"type": "minecraft:model", "model": "%s:item/%s" % (NS, ours)}
        if component:
            model3d(a, alt, ours + "_alt", NS + ":item/" + ours)
            on = {"type": "minecraft:condition", "property": "minecraft:using_item"} if component == "using_item" else {
                "type": "minecraft:condition", "property": "minecraft:has_component", "component": NS + ":" + component}
            plain = dict(on, on_true={"type": "minecraft:model", "model": "%s:item/%s_alt" % (NS, ours)}, on_false=plain)
        write(os.path.join(ASSETS, "items", ours + ".json"), {"model": plain})
        their_recipe(a, theirs, ours)
    their_recipe(a, "bloodlust", "bloodlust")
    icon(a, "skofnung_stone", "skofnung_stone")
    item_model("skofnung_stone", "generated", [NS + ":item/skofnung_stone"])
    their_recipe(a, "skofnung_stone", "skofnung_stone")
    vt = os.path.join(DATA, "minecraft", "tags", "item")
    tag(os.path.join(vt, "swords.json"), ours_ids(*RELICS))


def upgrades():
    """Each upgradable weapon's smithing: a Netherite Upgrade template, the weapon and a Starforge Shard give it back one
    level up (SoulsSmithingMixin sets the level)."""
    for ours in [o for _, o in WEAPONS] + list(GEO) + list(FLAT) + list(LOOKS) + list(KNIGHTS) + list(RELICS):
        write(os.path.join(DATA, NS, "recipe", "soulslike", "upgrade", ours + ".json"), {
            "type": "minecraft:smithing_transform", "template": "minecraft:netherite_upgrade_smithing_template",
            "base": NS + ":" + ours, "addition": NS + ":starforge_shard", "result": {"id": NS + ":" + ours}})


def bar_icon(move):
    """A 16x16 skill bar icon: a blade in a frame, glowing (the ability) or between two turning arrows (the switch)."""
    from PIL import Image, ImageDraw
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 15, 15], fill=(28, 22, 34, 255), outline=(150, 120, 70, 255))
    if move == "souls_ability":
        for r, c in ((6, (120, 60, 30, 255)), (4, (220, 130, 40, 255))):
            d.ellipse([8 - r, 8 - r, 8 + r, 8 + r], outline=c)
        d.line([4, 12, 11, 3], fill=(235, 235, 245, 255))
        d.line([5, 12, 12, 3], fill=(170, 170, 190, 255))
        d.line([3, 10, 6, 13], fill=(200, 160, 60, 255))
    else:
        d.line([3, 11, 9, 5], fill=(235, 235, 245, 255))
        d.line([7, 12, 13, 6], fill=(170, 170, 190, 255))
        d.line([3, 4, 8, 4], fill=(120, 200, 230, 255))
        d.polygon([(8, 2), (10, 4), (8, 6)], fill=(120, 200, 230, 255))
        d.line([8, 13, 13, 13], fill=(120, 200, 230, 255))
        d.polygon([(8, 11), (6, 13), (8, 15)], fill=(120, 200, 230, 255))
    return im


def bar_moves():
    """The skill bar's spells for the Soulslike keys, in Kingdoms: spell, icon, name and its place on the bar."""
    k = os.path.join(HERE, "..", "kingdoms", "src", "main", "resources")
    parts = os.path.join(k, "assets", "jaymoskingdoms", "lang", "parts", "soulslike_moves.json")
    lines = {}
    for move, name, what in BAR_MOVES:
        write(os.path.join(k, "data", "jaymoskingdoms", "spell", "move_" + move + ".json"), {
            "school": "spell_power:physical_melee", "range": 0.0, "tier": 1, "group": "power_moves", "type": "ACTIVE",
            "active": {"cast": {"duration": 0.0}}, "target": {"type": "NONE"},
            "deliver": {"type": "CUSTOM", "custom": {"handler": "jaymoskingdoms:power_move"}},
            "cost": {"exhaust": 0.0, "cooldown": {"duration": 0.5}}})
        bar_icon(move).save(os.path.join(k, "assets", "jaymoskingdoms", "textures", "spell", "move_" + move + ".png"))
        lines["spell.jaymoskingdoms.move_%s.name" % move] = name
        lines["spell.jaymoskingdoms.move_%s.description" % move] = what
    write(parts, lines)
    tag(os.path.join(k, "data", "jaymoskingdoms", "tags", "spell", "weapon_forms.json"), ["jaymoskingdoms:move_" + m for m, _, _ in BAR_MOVES])


def data():
    t = os.path.join(DATA, NS, "tags")
    write(os.path.join(t, "item", "moonstone_tool_materials.json"), {"values": ours_ids("moonstone", "verglas")})
    write(os.path.join(t, "item", "sovereign_souls.json"), {"values": ours_ids(*("sovereign_soul_" + s for s in SOULS))})
    write(os.path.join(t, "item", "demon_hearts.json"), {"values": ours_ids("demon_heart")})
    # the Moonstone Compass seeks the old mod's boss places: the Champion's Graves, or in the Nether the Decaying Kingdom
    write(os.path.join(t, "worldgen", "structure", "moonstone_compass", "overworld.json"), {"values": [kingdoms("champions_graves")]})
    write(os.path.join(t, "worldgen", "structure", "moonstone_compass", "nether.json"), {"values": [kingdoms("decaying_kingdom")]})
    vt = os.path.join(DATA, "minecraft", "tags")
    for tool in ("pickaxe", "axe", "shovel", "hoe"):
        tag(os.path.join(vt, "item", tool + "s.json"), ours_ids("moonstone_" + tool))
    tag(os.path.join(vt, "block", "mineable", "pickaxe.json"), ours_ids("verglas_block"))
    tag(os.path.join(vt, "block", "needs_iron_tool.json"), ours_ids("verglas_block"))
    # Kingdoms' bosses and monsters drop what their tags hold, and its altars take what their summons tags hold
    k = os.path.join(DATA, "jaymoskingdoms", "tags", "item")
    for boss, drops in BOSS_DROPS.items():
        write(os.path.join(k, "boss_drops", boss + ".json"), {"values": ids(drops)})
    for mob, drops in MOB_DROPS.items():
        write(os.path.join(k, "mob_drops", mob + ".json"), {"values": ids(drops)})
    for boss, items in SUMMONS.items():
        write(os.path.join(k, "summons", boss + ".json"), {"values": ids(items)})
    recipes()


def main(argv):
    if len(argv) != 1:
        print(__doc__)
        return 2
    a = os.path.join(argv[0], "src", "main", "resources", "assets", OLD)
    materials(a)
    lang(a)
    data()
    weapons(a)
    geo_weapons(a)
    looks(a)
    knights(a)
    relics(a)
    upgrades()
    bar_moves()
    print("wrote Soulslike Weaponry's Powers files")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
