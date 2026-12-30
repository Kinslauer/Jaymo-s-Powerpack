#!/usr/bin/env python3
"""The trader ships of the ten peoples (power/zfighter/outer/OuterShips): a freighter and a courier for each, all our own shapes.

    python3 tools/gen_outer_ships.py             writes assets/jaymospowers/outer_ships/shapes.json (read by the client's TraderShips)
    python3 tools/gen_outer_ships.py --look OUT  draws them all from the side and front into the picture OUT
A ship is boxes of vanilla block skins: [skin, x, y, z, w, h, d] in blocks, nose along +z, +x its right, its middle at 0. Skins that
move (magma, prismarine, sea lanterns) or are tinted by the land (grass, oak leaves) won't do: they're drawn plain. Each has a board out of its
right side where its trader stands: its top is y 0, and its middle is OuterShips.Kind's board blocks out.
"""
import json, os, sys

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = HERE + '/src/main/resources/assets/jaymospowers/outer_ships/shapes.json'
BOARD = {'freighter': 8.0, 'courier': 5.0}
# what each skin looks like from far off: for --look only
TONES = dict(calcite=0xDFE0DC, prismarine_bricks=0x63AB9E, dark_prismarine=0x335B4B, tube_coral_block=0x3157CE, brain_coral_block=0xCF5B9F, fire_coral_block=0xA3222E, horn_coral_block=0xD8C742,
             pearlescent_froglight_side=0xF5F0EF, cut_red_sandstone=0xBD6520, red_sandstone=0xB5621F, terracotta=0x985E43, gold_block=0xF6D03D, polished_blackstone_bricks=0x302B33,
             honeycomb_block=0xE5941D, stripped_oak_log=0xB19056, ochre_froglight_side=0xFAF5CE, orange_terracotta=0xA15325, yellow_terracotta=0xBA8523, amethyst_block=0x8561BF, purpur_block=0xA97DA9,
             quartz_block_bottom=0xECE5DE, purpur_pillar=0xAB81AB, cherry_planks=0xE2B2AC, cherry_leaves=0xE5ACC2, cherry_log=0x36202A, pink_wool=0xED8DAC, white_wool=0xE9ECEC, basalt_side=0x494A4E,
             redstone_block=0xAF1805, netherite_block=0x423D3F, shroomlight=0xF09246, jungle_log=0x554319, moss_block=0x596D2D, azalea_leaves=0x5A732C, flowering_azalea_leaves=0x636F3D,
             mushroom_stem=0xCBC4B9, jungle_planks=0xA07350, light_blue_wool=0x3AAFD9, birch_planks=0xC0AF79, blue_wool=0x35399D, iron_block=0xDCDCDC, spruce_planks=0x725430, blue_ice=0x74A8FD,
             packed_ice=0x8DB4FA, stripped_spruce_log=0x745A34, red_wool=0xA02722, brown_wool=0x724728, glowstone=0xAB8354, copper_block=0xC06B4F, cut_copper=0xBF6A50, exposed_copper=0xA17D67,
             weathered_cut_copper=0x6D916B, redstone_lamp_on=0x8E653C, dark_oak_planks=0x422B14, polished_andesite=0x848685, yellow_wool=0xF8C527, stripped_birch_log=0xC5B077)


class Ship:
    def __init__(self, people, kind):
        self.key, self.kind = people + '_' + kind, kind
        self.boxes, self.lamps, self.engines = [], [], []

    def box(self, skin, x, y, z, w, h, d):
        assert skin in TONES, skin
        self.boxes.append([skin, x, y, z, w, h, d])
        return self

    def mid(self, skin, y, z, w, h, d):
        return self.box(skin, -w / 2, y, z, w, h, d)

    def both(self, skin, x, y, z, w, h, d):
        return self.box(skin, x, y, z, w, h, d).box(skin, -x - w, y, z, w, h, d)

    def lamp(self, x, y, z, size, rgb):
        self.lamps.append([x, y, z, size, rgb])
        return self

    def engine(self, x, y, z, scale, twin=False):
        self.engines.append([x, y, z, scale])
        if twin:
            self.engines.append([-x, y, z, scale])
        return self

    def board(self, skin, hull):
        """The board their trader stands on, from the hull's side out."""
        out = BOARD[self.kind] + 1.5
        return self.box(skin, hull, -0.4, -1.5, out - hull, 0.4, 3)


def ships():
    out = []

    def new(people, kind):
        out.append(Ship(people, kind))
        return out[-1]

    # the Velari: a pale shell that a reef has grown over
    s = new('velari', 'freighter')
    s.mid('calcite', -4, -11, 9, 7, 20).mid('calcite', -3, -13, 7, 5, 24).mid('prismarine_bricks', -5, -9, 6, 1, 16).mid('dark_prismarine', -4.3, -10, 9.4, 1.6, 18)
    s.mid('calcite', -2, 11, 5, 4, 4).mid('prismarine_bricks', 3, -6, 6, 2, 11).mid('pearlescent_froglight_side', -1, 14.6, 3, 1.6, .8)
    s.both('tube_coral_block', 1, 5, -4, 1.4, 5, 1.4).both('brain_coral_block', 2, 3, -9, 2, 3, 2).mid('fire_coral_block', 5, 1, 1.6, 7, 1.6).mid('fire_coral_block', 9, .4, 5, 1, 2.8).mid('horn_coral_block', 5, -3, 1.2, 4, 1.2)
    s.both('tube_coral_block', 4.5, -2, 4, 2, 1, 5).both('brain_coral_block', 4.5, 1, -8, 1.6, 1.6, 5).both('dark_prismarine', 3, -3, -15, 2, 3, 4)
    s.board('prismarine_bricks', 4.5).engine(4, -1.5, -15, 2.2, True).lamp(0, 12.8, 1.8, 1.6, 0xB8FFF6).lamp(0, -5.6, 3, 1.2, 0xB8FFF6)
    s = new('velari', 'courier')
    s.mid('calcite', -2, -6, 4.4, 3.6, 11).mid('calcite', -1.4, 5, 3, 2.4, 3.4).mid('dark_prismarine', -2.4, -5, 3, .6, 9).both('tube_coral_block', 2.2, -.6, -5, 3, .6, 3.4).mid('fire_coral_block', 1.6, -4, .8, 4, 2.2)
    s.mid('pearlescent_froglight_side', -.6, 8.3, 1.6, 1, .5).mid('dark_prismarine', -1.2, -8, 2.4, 2, 2)
    s.board('prismarine_bricks', 2.2).engine(0, -.3, -8, 1.8).lamp(0, 6, -2.8, .9, 0xF07F86)

    # the Korrun: a stepped hill, that happens to fly
    s = new('korrun', 'freighter')
    s.mid('cut_red_sandstone', -5, -13, 13, 4, 26).mid('red_sandstone', -1, -11, 11, 3, 22).mid('terracotta', 2, -9, 9, 2.4, 17).mid('cut_red_sandstone', 4.4, -7, 7, 2, 12).mid('red_sandstone', 6.4, -4, 4.4, 1.6, 7)
    s.mid('gold_block', 1.9, -9.3, 9.6, .4, 17.6).mid('gold_block', 8, -2, 1.6, .8, 3).mid('terracotta', -6.4, -10, 9, 1.4, 20).mid('cut_red_sandstone', -3.6, 13, 8, 3, 2.4)
    s.both('polished_blackstone_bricks', 2.2, -4.6, -15, 3.4, 3.4, 2.4).mid('gold_block', -2.7, 15.2, 4, .8, .4)
    s.board('cut_red_sandstone', 5.5).engine(3.9, -3, -15.2, 2.6, True).lamp(0, 9.8, -.5, 1.6, 0xFFC45A)
    s = new('korrun', 'courier')
    s.mid('cut_red_sandstone', -2, -6, 5, 2.4, 12).mid('red_sandstone', .4, -5, 4, 1.6, 8).mid('terracotta', 2, -4, 3, 1.4, 4.6).mid('gold_block', .2, -5.2, 4.4, .3, 8.4).mid('polished_blackstone_bricks', -1.8, -7.6, 3, 2.2, 1.8).mid('red_sandstone', -1.6, 6, 3, 1.4, 1.6)
    s.board('cut_red_sandstone', 2.5).engine(0, -.7, -7.6, 2).lamp(0, 4, -1.8, .9, 0xFFC45A)

    # the Ixi: cells of a comb, stuck one to the next
    s = new('ixi', 'freighter')
    for i, (x, y) in enumerate(((0, 0), (5.2, 1.6), (-5.2, 1.6), (0, 4.6), (0, -4.6), (4.6, -3.4), (-4.6, -3.4))):
        back, long = (-11, 21) if i == 0 else (-9 + i % 3 * 1.6, 15 + i % 2 * 2)
        s.box('honeycomb_block', x - 2.4, y - 1.7, back, 4.8, 3.4, long).box('honeycomb_block', x - 1.6, y - 2.3, back + .3, 3.2, 4.6, long - .6)
        s.box('orange_terracotta', x - 2.5, y - 1.8, back + 3, 5, 3.6, .7).box('orange_terracotta', x - 2.5, y - 1.8, back + long - 4, 5, 3.6, .7)
        s.box('ochre_froglight_side', x - 1.1, y - 1.1, back + long - .2, 2.2, 2.2, .5)
    s.both('stripped_oak_log', 1.2, -.5, 10, .5, .5, 6).both('yellow_terracotta', 1, -.7, 15.4, 1, 1, 1)
    s.board('stripped_oak_log', 4.4).engine(0, 0, -11, 2.4).engine(4.6, -3.4, -8.6, 1.6, True).lamp(0, 7.6, -1, 1.4, 0xFFD070)
    s = new('ixi', 'courier')
    for x, y, back, long in ((0, 0, -6, 12), (2.6, .9, -4.4, 7), (-2.6, .9, -4.4, 7)):
        s.box('honeycomb_block', x - 1.4, y - 1, back, 2.8, 2, long).box('honeycomb_block', x - .9, y - 1.4, back + .2, 1.8, 2.8, long - .4).box('orange_terracotta', x - 1.5, y - 1.1, back + 2, 3, 2.2, .5)
    s.mid('ochre_froglight_side', -.7, 5.8, 1.4, 1.4, .4).both('stripped_oak_log', .6, .5, 5.6, .3, .3, 3.4)
    s.board('stripped_oak_log', 3.6).engine(0, 0, -6, 1.8).lamp(0, 2, -1, .8, 0xFFD070)

    # the Lumenid: a spindle of crystal in a white ring
    s = new('lumenid', 'freighter')
    s.mid('amethyst_block', -2, -14, 4, 4, 27).mid('amethyst_block', -1.2, 13, 2.4, 2.4, 4).mid('amethyst_block', -3, -8, 6, 6, 15).mid('purpur_block', -3.4, -9, 6.8, 6.8, 1.2).mid('purpur_block', -3.4, 6.4, 6.8, 6.8, 1.2)
    s.mid('quartz_block_bottom', 7, -8, 12, 1.4, 4).mid('quartz_block_bottom', -8.4, -8, 12, 1.4, 4).both('quartz_block_bottom', 7, -6, -8, 1.4, 12, 4).both('quartz_block_bottom', 5.6, 5.4, -8, 2, 2, 4).both('quartz_block_bottom', 5.6, -7.4, -8, 2, 2, 4)
    s.mid('purpur_pillar', 3, -6.6, 1, 4.2, 1.2).mid('purpur_pillar', -7.2, -6.6, 1, 4.2, 1.2).both('purpur_pillar', 3, -.5, -6.6, 4.2, 1, 1.2).both('amethyst_block', 2, -.4, -15, 1, 1, 7).mid('pearlescent_froglight_side', -1.4, -14.4, 2.8, 2.8, .6)
    s.board('quartz_block_bottom', 3).engine(0, 0, -14.6, 2.4).lamp(0, 9.2, -6, 1.5, 0xD8B8FF).lamp(0, -9.2, -6, 1.5, 0xD8B8FF)
    s = new('lumenid', 'courier')
    s.mid('amethyst_block', -1.2, -7, 2.4, 2.4, 13).mid('amethyst_block', -.6, 6, 1.2, 1.2, 3).mid('purpur_block', -1.6, -3, 3.2, 3.2, 1)
    s.mid('quartz_block_bottom', 3, -3, 5, .8, 2).mid('quartz_block_bottom', -3.8, -3, 5, .8, 2).both('quartz_block_bottom', 2.5, -3, -3, .8, 6, 2)
    s.board('quartz_block_bottom', 2.5).engine(0, 0, -7, 1.8).lamp(0, 4.4, -2, .9, 0xD8B8FF)

    # the Sennith: a garden that wanted to see something
    s = new('sennith', 'freighter')
    s.mid('cherry_planks', -3.4, -11, 8, 3, 21).mid('cherry_planks', -5, -9, 5, 1.6, 17).mid('cherry_planks', -2.6, 10, 5, 2.6, 4).mid('cherry_log', -1, -12, 9, .8, 23).both('cherry_log', 3.8, -.2, -11.4, .6, 1.2, 22)
    s.mid('cherry_log', -.2, -1, 1.4, 10, 1.4).mid('cherry_leaves', 7, -6, 11, 3.4, 11).mid('cherry_leaves', 10, -4, 7, 2.4, 7).both('cherry_leaves', 4.6, 6, -4, 3, 2.4, 6).both('cherry_log', 1, 6, -1, 4, .8, .8)
    s.mid('cherry_log', -.2, -9, 1, 6, 1).mid('cherry_leaves', 5, -12, 6, 2.6, 6).mid('pink_wool', -.3, 3, 6, .5, 6).mid('white_wool', -4, -14, 3, 3, 2)
    s.board('cherry_planks', 4).engine(0, -2.5, -14, 2.4).lamp(3, 5.4, 4, 1.1, 0xFFD8E8).lamp(-3, 5.4, 4, 1.1, 0xFFD8E8)
    s = new('sennith', 'courier')
    s.mid('cherry_planks', -1.8, -6, 4, 1.8, 11).mid('cherry_planks', -1.4, 5, 2.4, 1.4, 3).mid('cherry_log', 0, -6.4, 4.4, .4, 11.8).mid('cherry_log', .2, -1.5, .8, 4, .8).mid('cherry_leaves', 3.4, -4, 6, 2, 6).mid('cherry_leaves', 5.2, -2.6, 3.4, 1.2, 3.4)
    s.board('cherry_planks', 2).engine(0, -.8, -6, 1.8).lamp(0, 1.6, 4, .8, 0xFFD8E8)

    # the Corundi: a black wedge with the fire showing at the joins
    s = new('corundi', 'freighter')
    for i in range(6):
        s.mid('polished_blackstone_bricks' if i % 2 == 0 else 'basalt_side', -3 + i * .2, -12 + i * 4.4, 14 - i * 2, 5 - i * .5, 4.2).mid('redstone_block', -2.6 + i * .2, -8 + i * 4.4, 13.4 - i * 2, 4.2 - i * .5, .5)
    s.mid('netherite_block', 2, -10, 6, 2.4, 8).mid('redstone_block', 2.6, -2.2, 4, 1, .5).both('basalt_side', 6.4, -4.6, -13, 1.8, 7.4, 5).both('netherite_block', 6.8, 2.8, -13, 1, 3, 2.4).mid('netherite_block', -4.2, -11, 8, 1.4, 16)
    s.both('polished_blackstone_bricks', 2, -2, -14.4, 3, 3, 2.6)
    s.board('basalt_side', 6).engine(3.5, -.5, -14.4, 2.6, True).lamp(0, 5.4, -8, 1.3, 0xFF5A3A)
    s = new('corundi', 'courier')
    for i in range(4):
        s.mid('polished_blackstone_bricks' if i % 2 else 'basalt_side', -1.4 + i * .15, -6 + i * 3.4, 5.6 - i * 1.3, 2.4 - i * .4, 3.2).mid('redstone_block', -1.2 + i * .15, -2.9 + i * 3.4, 5.2 - i * 1.3, 2 - i * .4, .4)
    s.both('netherite_block', 2.6, -1, -7, .8, 3.4, 3).mid('netherite_block', 1, -5, 2, 1, 3)
    s.board('basalt_side', 2).engine(0, -.2, -6, 2).lamp(0, 2.4, -4, .8, 0xFF5A3A)

    # the Thalloi: a seed as long as a street, still in its husk
    s = new('thalloi', 'freighter')
    s.mid('jungle_log', -4, -9, 8, 7.4, 17).mid('jungle_log', -3, -12, 6, 5.4, 23).mid('jungle_log', -1.6, 11, 3, 3, 4).mid('moss_block', 3.2, -8, 7, 1, 14).mid('moss_block', 4, -5, 5, .8, 8).both('moss_block', 4, -1, -7, .6, 3, 11)
    s.mid('mushroom_stem', 4, 0, 1.4, 4, 1.4).mid('shroomlight', 7.6, -1.2, 4, 1.4, 4).mid('mushroom_stem', 4, -6, 1, 2.4, 1).mid('shroomlight', 6, -7, 3, 1, 3)
    s.mid('azalea_leaves', 4.6, 3, 6, 2, 5).both('flowering_azalea_leaves', 3.6, 1.4, -4, 2.4, 2.4, 5).both('jungle_planks', 1.4, -5.6, -13, .7, 2.4, 9).both('jungle_planks', 2.8, -4.6, -16, .5, .8, 9).mid('jungle_planks', -5, -15, .7, .7, 8)
    s.board('jungle_planks', 4).engine(0, -.4, -12, 2.4).lamp(0, 8.6, .7, 2, 0xFFC080)
    s = new('thalloi', 'courier')
    s.mid('jungle_log', -1.8, -5, 3.8, 3.4, 9).mid('jungle_log', -1.2, -6.6, 2.6, 2.4, 13).mid('moss_block', 1.5, -4, 3.2, .6, 7).mid('azalea_leaves', 2, -2, 2.6, 1.4, 3).mid('mushroom_stem', 2, 2, .6, 1.8, .6).mid('shroomlight', 3.6, 1.4, 1.8, .7, 1.8).both('jungle_planks', 1.2, -1.8, -9, .4, .4, 5)
    s.board('jungle_planks', 1.8).engine(0, 0, -6.6, 1.7).lamp(0, 4, 2.3, 1, 0xFFC080)

    # the Kaavi: all sail
    s = new('kaavi', 'freighter')
    s.mid('birch_planks', -2.6, -9, 4.4, 3, 19).mid('birch_planks', -1.8, 10, 2.6, 2, 4).mid('stripped_birch_log', .4, -10, 5, .5, 21).mid('stripped_birch_log', .8, -.6, .8, 9, .8)
    for i, (skin, wide, back) in enumerate((('white_wool', 18, -3), ('light_blue_wool', 15, -5), ('white_wool', 12, -7), ('blue_wool', 8, -9))):
        s.mid(skin, 2.6 + i * 1.9, back, wide, .5, 5.4 - i * .5)
    s.both('white_wool', 2.2, -.4, -7, 5, .4, 12).both('light_blue_wool', 7.2, -.1, -6, 3.4, .4, 8).both('blue_wool', 10.6, .2, -5, 2, .4, 4).both('white_wool', .4, -1, -14, 2.4, .4, 5).mid('light_blue_wool', 0, -14, .5, 4, 5)
    s.board('birch_planks', 2.2).engine(0, -1.2, -9.4, 2.2).lamp(0, 10.6, -.2, 1.2, 0xC8E8FF)
    s = new('kaavi', 'courier')
    s.mid('birch_planks', -1.2, -4, 2, 1.6, 9).mid('birch_planks', -.8, 5, 1.2, 1, 3).both('white_wool', 1, .2, -4, 4, .3, 6).both('light_blue_wool', 5, .4, -4, 2.6, .3, 4).both('blue_wool', 7.6, .6, -4, 1.4, .3, 2).mid('light_blue_wool', .4, -6.4, .4, 2.6, 3).mid('stripped_birch_log', .4, -4.4, 2.3, .3, 9.4)
    s.board('birch_planks', 1).engine(0, -.4, -4.4, 1.7).lamp(0, 3.2, -5, .7, 0xC8E8FF)

    # the Murrel: a longship, with a stove in it
    s = new('murrel', 'freighter')
    s.mid('spruce_planks', -4, -10, 7, 3.4, 20).mid('spruce_planks', -5, -8, 4, 1, 16).both('stripped_spruce_log', 3.4, -1.4, -11, .8, 1.6, 22).mid('spruce_planks', -2.4, 10, 4, 3.4, 3).mid('spruce_planks', .6, 12.4, 1.6, 4.4, 1.4).mid('spruce_planks', 4.4, 13, 1.6, 1.4, 2.6)
    s.mid('spruce_planks', -2, -13, 4.4, 3.6, 3).mid('spruce_planks', 1.4, -13.6, 1.6, 4, 1.2).mid('stripped_spruce_log', -.6, -.4, 1, 10.4, 1).mid('red_wool', 3, -.2, 11, 2, .5).mid('white_wool', 5, -.1, 11, 2, .5).mid('red_wool', 7, 0, 11, 2, .5).mid('stripped_spruce_log', 9, -.3, 12, .7, .7)
    s.mid('blue_ice', -5.6, -9, 6, .8, 15).mid('packed_ice', -4.2, 11, 5, 1, 3).mid('spruce_planks', -.6, -8.6, 5, 3, 5).mid('brown_wool', 2.4, -9, 5.8, .7, 5.8).mid('polished_andesite', 2.4, -7.6, 1.2, 2.6, 1.2)
    for z in (-7, -3.4, 2.4, 6):
        s.both('red_wool' if z in (-7, 2.4) else 'white_wool', 4.2, -1.6, z, .4, 2, 2)
    s.board('spruce_planks', 3.5).engine(0, -3, -13, 2.4).lamp(0, 3, 13.4, 1, 0xFFD9A0).lamp(0, 5.6, -7, 1, 0xFF9A50)
    s = new('murrel', 'courier')
    s.mid('spruce_planks', -1.8, -5, 3.4, 1.8, 10).both('stripped_spruce_log', 1.6, -.4, -5.4, .4, .8, 10.8).mid('spruce_planks', -1.2, 5, 2, 2, 1.6).mid('spruce_planks', .6, 6, .9, 2.6, .8).mid('stripped_spruce_log', 0, -.4, .6, 5, .6).mid('red_wool', 1.6, -.2, 5.4, 1.2, .3).mid('white_wool', 2.8, -.1, 5.4, 1.2, .3).mid('blue_ice', -2.3, -4, 2.6, .5, 8).mid('spruce_planks', -1, -6.4, 2, 2, 1.4)
    s.board('spruce_planks', 1.8).engine(0, -.8, -6.4, 1.7).lamp(0, 2, 6.8, .7, 0xFFD9A0)

    # the Ferrik: whatever was to hand, riveted to whatever else was
    s = new('ferrik', 'freighter')
    s.mid('copper_block', -4, -8, 8, 7, 9).mid('cut_copper', -3.4, 1, 7, 6, 7).mid('exposed_copper', -2.6, 8, 5, 4.6, 4).mid('iron_block', -4.3, -4.4, 8.6, 7.6, .7).mid('iron_block', -3.7, 4, 7.6, 6.6, .6).mid('redstone_lamp_on', -.6, 11.8, 3, 1.6, .5)
    s.box('weathered_cut_copper', -6.6, -2, -10, 2.8, 4.4, 9).box('exposed_copper', 3.8, -3.4, -11, 2.6, 2.6, 9).box('iron_block', -1.4, 3, -6, 2.8, 2.6, 3).box('copper_block', 1.8, 3, -2, 1, 4.6, 1).box('weathered_cut_copper', 1.5, 7.2, -2.3, 1.6, .8, 1.6).box('copper_block', -3.2, 2.6, 2, 1, 3, 1)
    s.box('cut_copper', -5.4, -6.4, -3, 2.4, 2.4, 6).box('polished_andesite', 1, -6, -5, 3.4, 2, 8).mid('iron_block', -2.6, -10.6, 3.6, 3.6, 2.8).box('iron_block', -8, -.8, -4, 1.6, 1.6, 1.6).box('exposed_copper', 2, 5, 1, .4, .4, 9)
    s.board('cut_copper', 3.5).engine(0, -.8, -10.6, 2.8).engine(5.1, -2.1, -11, 1.4).lamp(2.3, 8.6, -1.5, 1.1, 0xFFB050).lamp(0, .2, 12.6, 1.4, 0xFFE0A0)
    s = new('ferrik', 'courier')
    s.mid('copper_block', -1.6, -4, 3.4, 3.2, 5).mid('cut_copper', -1.3, 1, 2.8, 2.6, 4).mid('iron_block', -1.8, 0, 3.7, 3.6, .5).box('exposed_copper', -3.2, -1, -5.4, 1.4, 1.4, 5).box('weathered_cut_copper', .3, 1.6, -3, .6, 2, .6).mid('redstone_lamp_on', -.5, 4.9, 1.4, 1, .4).mid('iron_block', -1.1, -5.6, 2, 2, 1.6)
    s.board('cut_copper', 1.7).engine(0, -.1, -5.6, 2).engine(-2.5, -.3, -5.4, 1).lamp(0, 0, 5.6, .9, 0xFFE0A0)
    return out


def look(out):
    from PIL import Image, ImageDraw
    all_ships = ships()
    size, scale = 300, 8
    sheet = Image.new('RGB', (size * 4, size * 10), (10, 12, 22))
    for n, ship in enumerate(all_ships):
        img = Image.new('RGB', (size, size), (10, 12, 22))
        draw = ImageDraw.Draw(img)
        # from ahead, above and to the right, painter's order
        faces = []
        a, b, c, e = 0.8, 0.6, 0.35, 0.94

        def at(x, y, z):
            u, v = x * a - z * b, x * b + z * a
            return size / 2 + u * scale, size / 2 - (y * e - v * c) * scale, v * e + y * c

        for skin, x, y, z, w, h, d in ship.boxes:
            t = TONES[skin]
            t = (t >> 16 & 255, t >> 8 & 255, t & 255)
            for shade, quad in ((1.0, ((x, y + h, z), (x + w, y + h, z), (x + w, y + h, z + d), (x, y + h, z + d))), (.6, ((x, y, z + d), (x + w, y, z + d), (x + w, y + h, z + d), (x, y + h, z + d))),
                                (.78, ((x + w, y, z), (x + w, y, z + d), (x + w, y + h, z + d), (x + w, y + h, z)))):
                (p0, p1, p2, p3) = quad
                n1, n2 = 6, 6
                for i in range(n1):
                    for j in range(n2):
                        def lerp(s, r):
                            return tuple((p0[k] * (1 - s) + p1[k] * s) * (1 - r) + (p3[k] * (1 - s) + p2[k] * s) * r for k in range(3))
                        q = [at(*lerp(s, r)) for s, r in ((i / n1, j / n2), ((i + 1) / n1, j / n2), ((i + 1) / n1, (j + 1) / n2), (i / n1, (j + 1) / n2))]
                        faces.append((sum(p[2] for p in q), [p[:2] for p in q], tuple(int(k * shade) for k in t)))
        for _, q, t in sorted(faces, key=lambda f: f[0]):
            draw.polygon(q, fill=t)
        for x, y, z, s, t in ship.lamps:
            u, v, _ = at(x, y, z)
            draw.ellipse((u - s * 4, v - s * 4, u + s * 4, v + s * 4), fill=(t >> 16 & 255, t >> 8 & 255, t & 255))
        draw.text((6, 4), ship.key, fill=(200, 200, 200))
        sheet.paste(img, (n % 4 * size, n // 4 * size))
    sheet.crop((0, 0, size * 4, size * 5)).save(out)


def main():
    if '--look' in sys.argv:
        look(sys.argv[sys.argv.index('--look') + 1])
        return
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    whole = {s.key: {'boxes': [[b[0]] + [round(v, 3) for v in b[1:]] for b in s.boxes], 'lamps': s.lamps, 'engines': [[round(v, 3) for v in e] for e in s.engines]} for s in ships()}
    with open(OUT, 'w') as f:
        f.write('{\n' + ',\n'.join('\t' + json.dumps(k) + ': ' + json.dumps(v, separators=(',', ':')) for k, v in whole.items()) + '\n}\n')
    print(len(whole), 'ships,', sum(len(v['boxes']) for v in whole.values()), 'boxes')


if __name__ == '__main__':
    main()
