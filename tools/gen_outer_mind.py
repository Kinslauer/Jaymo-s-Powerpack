"""Makes the face of Ommer, the living world (com.jaymospowers.power.zfighter.outer.OuterMind): its GeckoLib model, movements, skin and
glow; the picture of its cutting; its world's biome; and its words. All of it is ours. Run from the repository root:

    python3 tools/gen_outer_mind.py            (writes the files)
    python3 tools/gen_outer_mind.py look out.png [ommer_mind[:animation[:time]] ...]   (draws it, to look at)
"""
import json
import os
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_shore_beasts as g  # noqa: E402
from gen_shore_beasts import keys, ramp, rx, rz, wave  # noqa: E402

NS, ASSETS, DATA = g.NS, g.ASSETS, g.DATA
g.BEASTS.clear()
g.SKINS.update({
    "mossy": (ramp("2E5228 40703A 568C4C 72A866 94C486"), "shag"),
    "flesh": (ramp("B86A7E D08898 E4A4B2 F2C0CA FCDCE2"), "smooth"),
    "white": (ramp("C8C4BC DAD6CE E8E6E0 F4F2EE FFFFFF"), "smooth"),
    "iris": (ramp("1E8A78 2CAC94 44CCB0 78E8D0 C0FFF0"), "glow"),
    "bulb": (ramp("F0B0D8 F8C8E6 FFDCF0 FFECF8 FFFFFF"), "glow"),
    "petal": (ramp("E890B8 F2A8C8 FAC0D8 FFD8E8 FFF0F6"), "leaf"),
})

b = g.beast("ommer_mind", "Ommer", (3.6, 3.2), ("568C4C", "F2C0CA"))
b.bone("root", None, (0, 0, 0))
b.bone("head", "root", (0, 6, 4), (-24, -6, -10, 48, 34, 30, "mossy"), (-19, 28, -6, 38, 7, 22, "mossy"), (-12, 35, -2, 24, 3, 14, "mossy"), (-27, 2, -4, 54, 16, 20, "mossy"),
       (-20, 8, -11, 40, 15, 2, "flesh"), (-22, 23, -16, 44, 6, 8, "mossy"), (-4, 9, -18, 8, 15, 8, "mossy"), (-5, 8, -19, 10, 5, 8, "mossy"), (-14, 5, -12.6, 28, 3, 4, "flesh"),
       (-20, 35, 2, 6, 2, 6, "petal"), (13, 35, 4, 5, 2, 5, "petal"), (-3, 38, 2, 7, 2, 6, "petal"))
b.bone("jaw", "head", (0, 4, 2), (-18, -8, -15, 36, 10, 14, "mossy"), (-14, 1, -14, 28, 3, 6, "flesh"), (-9, -11, -16, 18, 5, 5, "mossy"), rot=(3, 0, 0))
b.both("eye", "head", (12, 16, -12), (6, 11, -13.4, 12, 10, 3, "white"))
b.both("pupil", "eye_", (12, 16, -13), (8.5, 12.4, -14.2, 7, 7, 1.4, "iris"), (10.5, 14.4, -14.6, 3, 3, 1, "abyss"))
b.both("lid", "head", (12, 22, -13), (5.4, 21.4, -15.4, 13.2, 10.4, 4, "mossy"))
b.both("stalk", "head", (13, 34, 4), (12, 33, 3, 2, 14, 2, "flesh"), (10.4, 46, 1.4, 5.2, 5.2, 5.2, "bulb"), rot=(-6, 0, -16))
b.both("hand", "root", (36, 0, -10), (29, -3, -16, 13, 9, 16, "mossy"), (30, 6, -12, 10, 2, 9, "petal"))
for i in range(3):
    b.both("finger%d" % i, "hand_", (31.5 + 4.2 * i, 3, -16), (29.7 + 4.2 * i, -3, -25 + abs(i - 1), 3.6, 7, 10, "mossy"))
blink = keys((0, 0), (0.42, 0), (0.46, -9.6), (0.5, 0), (0.88, 0), (0.92, -9.6), (0.96, 0), (1, 0))
b.anim("idle", 6.0, True, 12, head=(lambda t: (2 * wave(1)(t), 0, 1.5 * wave(1, 0.25)(t)), lambda t: (0, 0.8 * wave(1)(t), 0)), stalk_l=rz(wave(7)), stalk_r=rz(wave(-7, 0.1)), jaw=rx(wave(1.5)),
       lid_l=(None, lambda t: (0, blink(t), 0)), lid_r=(None, lambda t: (0, blink(t), 0)), **{"finger%d_l" % i: rx(wave(5, 0.1 * i)) for i in range(3)})
b.anim("rise", 1.6, False, 10, root=(None, lambda t: (0, -62 * (1 - t) ** 2, 0)), head=rx(keys((0, -26), (0.7, 6), (1, 0))), lid_l=(None, lambda t: (0, -9.6 * min(1, 2.4 - 2.4 * t), 0)), lid_r=(None, lambda t: (0, -9.6 * min(1, 2.4 - 2.4 * t), 0)))
b.anim("sink", 1.4, "hold_on_last_frame", 10, root=(None, lambda t: (0, -62 * t * t, 0)), lid_l=(None, lambda t: (0, -9.6 * min(1, 3 * t), 0)), lid_r=(None, lambda t: (0, -9.6 * min(1, 3 * t), 0)))
b.anim("talk", 1.6, False, 12, jaw=rx(lambda t: 11 * abs(wave(1, 0, 3)(t))), stalk_l=rx(wave(12, 0, 2)), stalk_r=rx(wave(12, 0.2, 2)))

WORDS = {
    "hello.first": "Small. Warm. Two feet. You're walking on me, did you know? Don't stop. I like it.\n\nI don't come up for everybody. Kneel a while with your hands empty, anywhere on me, and I will for you.",
    "hello.0": "Two feet. The same two feet. I kept your footprints.",
    "hello.1": "There you are. The moss said so before I looked.",
    "hello.2": "You came down softly. The last thing that landed on me was a rock, and it didn't say hello.",
    "hello.friend": "You. Come and sit where it's soft. I've been thinking about everything you brought me.",
    "cross": "No. You've been digging in me, or worse, and I'm sore. Go and be somewhere else until it's stopped.",
    "sore": "That hurt, you know. The digging. I'm telling you because I think you didn't know.",
    "who": "I'm the ground. And the green on it, and the slow thing underneath that does the thinking. The first ones who came called me Ommer. It was their word for stay.",
    "them": "They came in one broken ship, and lived in my folds for nine hundred years. I learned to talk by listening to them sleep.\n\nThen the light of the place they'd come from went strange, and they had cousins there, so they went to see. I've kept their houses. You'll have walked past some.",
    "alone": "I called to the other worlds, after. The ones you'd see from here. They're only rock. Rock is very patient, but it isn't company.\n\nI haven't slept since. If I slept I might dream them, and then I'd have to wake up. But you can sleep. I'd like that.",
    "rest": "Lie still, then. I'll hold the wind off.",
    "rested": "You talk when you sleep. Nothing bad.",
    "rest.again": "You've only just got up. Come back tomorrow. I'm not going anywhere.",
    "news": "I hear a long way. There's a world called %s, out in %s. It turns with a little catch in it, like a door. Go and see why.",
    "news.none": "There's nothing left out there that I can hear and you haven't stood on. You must be very tired.",
    "news.later": "I told you one today. I have to listen a while to be sure of another.",
    "want": "They left me their houses but they took their things. I've never seen %s close to. Would you bring me one?",
    "want.all": "You've brought me everything I could think of. I've put it all where I can feel it.",
    "want.no": "That's all right. I've waited longer for less.",
    "thanks.candle": "Oh. It's a very small sun, and it stays where you put it. They used to have one lit in every window. I never knew what the warm spots were.",
    "thanks.bell": "Do it again. No, do it again. That's what that was! Every seventh morning, for nine hundred years.",
    "thanks.clock": "It's counting something. It's so worried about it. I'll keep it in the shade.",
    "thanks.cake": "You eat this? On purpose, together, once a year each? No wonder you leave each other so slowly.",
    "thanks.painting": "It's a place, but flat, and nobody can go there. And you hang it up so as to be sad at it. I understand that completely.",
    "thanks.book": "They used to go quiet and look down for hours. I thought they were praying to their hands.",
    "thanks.apple": "This one I know what to do with. Come back in a hundred years.",
    "thanks.saddle": "So that somebody else can carry you. And they let you. That's the kindest thing I've heard all century.",
    "cutting": "\n\nHere. It's a piece of me. Hold it against any ground, anywhere, and I'll be under you there as well. Once a day. It gets tired.",
    "heart": "\n\nThat's all of them. Hold still. There. I've put a little of myself in with you, behind the ribs, where there was room. You'll be harder to stop.",
    "back": "Good. Ask me something else.",
    "thing.candle": "a candle",
    "thing.bell": "a bell",
    "thing.clock": "a clock",
    "thing.cake": "a cake",
    "thing.painting": "a painting",
    "thing.book": "a book",
    "thing.apple": "an apple",
    "thing.saddle": "a saddle",
    "opt.who": "What are you?",
    "opt.them": "Who were the first ones?",
    "opt.alone": "Are you alone here?",
    "opt.rest": "Can I rest here?",
    "opt.news": "What can you hear out there?",
    "opt.want": "Is there anything you'd like?",
    "opt.give": "Here. I've brought %s.",
    "opt.later": "I'll see what I can do.",
    "opt.back": "Something else.",
}


def cutting():
    """The cutting: a curl of moss with a pink stalk and a light at the end of it."""
    from PIL import Image
    rows = ["................", "..........PPP...", ".........PWWWP..", ".........PWWWP..", ".........PPWPP..", "..........fF....", ".........fF.....", "........fF......",
            "....g...fF.g....", "...gGg..fF.Gg...", "...gGGg.fFgGg...", "....gGGgfFGg....", ".....gGGGGGg....", "....gGLGGLGGg...", "....gGGGLGGGg...", ".....ggggggg...."]
    colour = {"P": "F0B0D8", "W": "FFF4FA", "f": "D08898", "F": "F2C0CA", "g": "2E5228", "G": "568C4C", "L": "94C486"}
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), tuple(int(colour[c][i:i + 2], 16) for i in (0, 2, 4)) + (255,))
    return img


def main():
    geo, anims, img, glow = g.make(b)
    g.write(f"{ASSETS}/geckolib/models/entity/{b.name}.geo.json", geo)
    g.write(f"{ASSETS}/geckolib/animations/entity/{b.name}.animation.json", anims)
    img.save(f"{ASSETS}/textures/entity/{b.name}.png")
    glow.save(f"{ASSETS}/textures/entity/{b.name}_glowmask.png")
    os.makedirs(f"{ASSETS}/textures/item/outer", exist_ok=True)
    cutting().save(f"{ASSETS}/textures/item/outer/ommers_cutting.png")
    g.write(f"{ASSETS}/models/item/outer/ommers_cutting.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/outer/ommers_cutting"}})
    g.write(f"{ASSETS}/items/ommers_cutting.json", {"model": {"type": "minecraft:model", "model": f"{NS}:item/outer/ommers_cutting"}})
    with open(f"{DATA}/worldgen/biome/outer_grove.json") as f:
        biome = json.load(f)
    a = biome["attributes"]
    spawns = a["minecraft:gameplay/natural_mob_spawns"]["argument"]["spawns_by_category"]
    spawns["monster"] = []
    spawns["creature"] = [{"type": "minecraft:" + who, "count": {"type": "minecraft:uniform", "min_inclusive": 2, "max_inclusive": 4}, "weight": 5} for who in ("sheep", "rabbit", "bee")]
    a["minecraft:visual/sky_color"] = "#f0c8d8"
    a["minecraft:visual/fog_color"] = "#f8e0e8"
    a["minecraft:visual/ambient_particles"] = {"argument": [{"particle": {"type": "minecraft:spore_blossom_air"}, "probability": 0.003}], "modifier": "append"}
    biome["effects"] = {"water_color": "#d890a8", "grass_color": "#6cae5c", "foliage_color": "#74b464"}
    g.write(f"{DATA}/worldgen/biome/outer_living.json", biome)
    lang = {f"space.{NS}.outer.ommer": "Ommer", f"entity.{NS}.ommer_mind": "Ommer", f"item.{NS}.ommers_cutting": "Ommer's Cutting",
            f"item.{NS}.ommers_cutting.tip": "Use it on any ground to rest as you would on Ommer, once a day.",
            f"message.{NS}.ommer.tired": "It's tired. Tomorrow.", f"message.{NS}.ommer.ground": "It needs ground to be held against.",
            f"message.{NS}.ommer.flinch": "The ground flinches.", f"message.{NS}.ommer.broken": "You stirred. It wasn't a proper rest."}
    lang.update({f"talk.{NS}.ommer.{key}": words for key, words in WORDS.items()})
    g.write(f"{ASSETS}/lang/parts/outer-mind.json", lang)


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "look":
        g.look(sys.argv[2], sys.argv[3:])
    else:
        main()
