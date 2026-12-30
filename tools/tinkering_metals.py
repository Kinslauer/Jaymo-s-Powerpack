#!/usr/bin/env python3
"""The tool materials and molten metals that are ours and not Tinkers': the one table that tools/tinkering_data.py
(their data) and tools/tinkering_art.py (their pictures) both write from.

Numbers: head is (durability, mining speed, attack, tier); handle (durability, mining speed, attack, attack speed);
limb (durability, draw speed, velocity, accuracy); grip (durability, accuracy, attack). Shares are 0.1 = +10%.
ramp is the metal's colours for Tinkers' greys 63, 102, 140, 178, 216 and 255.
"""

DRAGON_BONE = dict(
    tier=3, head=(560, 6.5, 2.75, "diamond"), handle=(.05, 0, .05, .1), limb=(560, 0, .15, .05), grip=(.05, .05, 2.75),
    cast=False, arrow=True, repair=1)

# id: everything about it
MATERIALS = {
    "silver_steel": dict(
        tier=3, head=(650, 6.25, 2.5, "diamond"), handle=(.1, .05, .05, .05), limb=(560, -.1, .1, 0), grip=(.05, 0, 2.5),
        plating=((242, 2), (352, 6), (330, 5), (286, 2), 1, 0, 396), cast=True, temperature=1250,
        traits={"melee_harvest": ["tconstruct:smite"], "ranged": ["tconstruct:holy"], "armor": ["tconstruct:consecrated"]},
        ramp="2F353B 576069 7C8792 A5B2BC DDE9F2 EBF6FF"),
    "star_metal": dict(
        tier=3, head=(640, 7.5, 2, "diamond"), handle=(0, .1, 0, .1), limb=(640, .1, .05, .1), grip=(0, .1, 2), cast=True,
        arrow=True, temperature=1300, traits=["jaymospowers:starlit"], ramp="312742 584A6F 7D6E97 A899C0 E4D9F5 EFE6FF"),
    "bog_iron": dict(
        tier=2, head=(340, 5.5, 2.5, "iron"), handle=(.15, -.05, .05, -.05), limb=(340, -.25, .1, -.05), grip=(.15, -.05, 2.5),
        cast=True, temperature=1100, traits=["tconstruct:jagged"], ramp="2B180F 4D2E1D 6B422B 8A5A3C B17A54 D1956A"),
    "glimmer": dict(
        tier=4, head=(900, 8.5, 3, "diamond"), handle=(.05, .1, .05, .05), limb=(900, .1, .1, .1), grip=(.05, .1, 2.5), cast=True,
        arrow=True, temperature=1300, traits=["tconstruct:enhanced"], ramp="281B35 4A345E 6B4C82 8F69A8 BF93D8 E8B8FF"),
    "null_iron": dict(
        tier=4, head=(1900, 6.5, 4.5, "netherite"), handle=(.2, -.1, .15, -.1), limb=(1900, -.3, .25, -.1), grip=(.2, -.1, 3.5),
        cast=True, temperature=1500, traits=["jaymospowers:nulling"], ramp="15171A 26282F 343841 444954 595F6C 6A7180"),
    "pale_alloy": dict(
        tier=2, head=(300, 6.5, 2, "iron"), handle=(.05, .05, 0, .05), cast=True, temperature=1150, traits=["tconstruct:enhanced"],
        ramp="676F88 8994AF A7B2CA C6D2E6 E0E7F4 F4F8FF"),
    "rust_iron": dict(
        tier=2, head=(420, 6, 2.5, "iron"), handle=(.1, 0, .05, 0), cast=True, temperature=1100, traits=["tconstruct:magnetic"],
        ramp="662D19 863C20 A04B28 BB5B30 D17643 E28C54"),
    "ice_iron": dict(
        tier=2, head=(380, 7, 2, "iron"), handle=(.05, .1, 0, 0), cast=True, temperature=1150, traits=["tconstruct:stonebound"],
        ramp="396690 5188B6 6DA6CE 8AC6E7 B7E1F4 DCF6FF"),
    "cinder_bronze": dict(
        tier=3, head=(640, 7, 2.5, "diamond"), handle=(.1, .05, .05, 0), cast=True, temperature=1300, traits=["tconstruct:searing"],
        ramp="733513 9E4B19 BC601E DC7724 F09E41 FFBE5A"),
    "void_shard": dict(
        tier=3, head=(500, 8, 3, "diamond"), handle=(-.1, .1, .1, .1), cast=True, arrow=True, temperature=1400,
        traits=["tconstruct:pierce"], ramp="2E1555 422076 582F98 6F3FBC 9A69E1 BE8CFF"),
    "amber_bronze": dict(
        tier=2, head=(460, 6.5, 2, "iron"), handle=(.15, 0, 0, .05), cast=True, temperature=1100, traits=["tconstruct:solar_powered"],
        ramp="764D13 9E6A1A BC8423 DC9F2C F0BD50 FFD66E"),
    # the Far Shore's first metals (power/zfighter/farshore): one of them made is enough for all six worlds there
    "duskiron": dict(
        tier=4, head=(1250, 8, 3.25, "netherite"), handle=(.05, .05, .05, .05), cast=True, temperature=1350, traits=["jaymospowers:duskward"],
        ramp="231F30 3A344A 554C62 8A6A55 C99648 F2C46A"),
    "tidesteel": dict(
        tier=4, head=(1100, 8, 3, "netherite"), handle=(.1, .05, 0, .05), cast=True, temperature=1300, traits=["jaymospowers:tidal"],
        ramp="0E3338 1C5A61 2F8F96 55B6B4 93DCCD D6F7EC"),
    "twinsilver": dict(
        tier=4, head=(980, 7.5, 3, "netherite"), handle=(0, 0, .05, .15), cast=True, arrow=True, temperature=1300, traits=["jaymospowers:twinned"],
        ramp="4A2C22 75483A 9A8078 B9BCC6 D8DCE4 F6F8FC"),
    "stormglass": dict(
        tier=4, head=(760, 9, 3.5, "netherite"), handle=(-.05, .1, .05, .1), cast=True, arrow=True, temperature=1400, traits=["jaymospowers:gathering"],
        ramp="2E5A56 4F8C84 7FBFB2 A9E0D4 D5F6EE FFFFFF"),
    "marrowsteel": dict(
        tier=4, head=(1500, 7, 3.25, "netherite"), handle=(.2, 0, .05, 0), cast=True, temperature=1350, traits=["jaymospowers:knitting"],
        ramp="4C1E1A 8C3A30 B08C70 D3BF9C EBDDC0 FBF4E4"),
    "gearbrass": dict(
        tier=4, head=(1350, 7.5, 2.75, "netherite"), handle=(.1, .1, 0, .05), cast=True, temperature=1300, traits=["jaymospowers:wound"],
        ramp="33302F 5C534A 8A6A30 B8893C DDB45C F7DD98"),
    "ember_dragon_bone": dict(DRAGON_BONE, traits=["jaymospowers:ember_marrow"], ramp="3A160E 7B361E AB6B49 DA9F72 E7BA91 FAE2BE"),
    "rime_dragon_bone": dict(DRAGON_BONE, traits=["jaymospowers:rime_marrow"], ramp="283E5C 567CA0 87ABC6 B7DAEB CEE7F3 EEFAFF"),
    "venom_dragon_bone": dict(DRAGON_BONE, traits=["jaymospowers:venom_marrow"], ramp="223414 50682A 849952 B7C97A CDDB98 ECF4C4"),
    "storm_dragon_bone": dict(DRAGON_BONE, traits=["jaymospowers:storm_marrow"], ramp="2C2846 5C5885 8E8DB3 BFC1E0 D6D7ED F6F6FF"),
    "deep_tooth": dict(
        tier=2, head=(280, 4.5, 2.25, "iron"), handle=(-.1, 0, .05, .1), limb=(280, .1, -.05, .05), grip=(-.1, .05, 2.25), cast=False,
        arrow=True, repair=1, traits=["jaymospowers:hooked"], ramp="46342C 85755F B0A38B DAD0B6 E5DEC8 F6F2E2"),
    # what the Parthenon's own soldiers are held together with (power/zfighter/parthenon): it mends whatever it's in
    "mendsteel": dict(
        tier=4, head=(1100, 7.5, 3, "netherite"), handle=(.1, .05, .05, 0), limb=(1000, 0, .1, .05), grip=(.1, .05, 3),
        plating=((280, 3), (410, 7), (380, 6), (330, 3), 1.5, 0, 480), cast=True, temperature=1400, traits=["jaymospowers:self_mending"],
        ramp="1E2A2C 3A5052 5E7C7C 8FA9A2 D9A25C FFD9A0"),
}

# molten things that make no tool part: the realm steels, and ash (not a metal)
FLUIDS = {"deep_steel": 1250, "bright_steel": 1150, "ash_bronze": 1100, "ash": 900}

GREYS = (63, 102, 140, 178, 216, 255)


def ramp(material):
    """[(grey, (r, g, b))] from black up, as Tinkers' palettes are."""
    colours = [tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) for c in MATERIALS[material]["ramp"].split()]
    return [(0, (0, 0, 0))] + list(zip(GREYS, colours))


def stats_of(material):
    """The part kinds it can make, by Tinkers' stat names."""
    m = MATERIALS[material]
    out = ["head", "handle", "binding", "repair_kit"]
    if "limb" in m:
        out += ["limb", "grip"]
    if m.get("arrow"):
        out.append("arrow_head")
    if "plating" in m:
        out += ["armor_plating", "plating_helmet", "plating_chestplate", "plating_leggings", "plating_boots", "plating_shield",
                "maille", "armor_maille"]
    return out
