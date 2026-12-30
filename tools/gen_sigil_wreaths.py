#!/usr/bin/env python3
"""Draws the Farwatch's sigil wreaths (docs/Farwatch-Wreaths-Plan.md): each wreath's 16x16 item icon with its model files, and its
powers' 16x16 skill-bar icons. Every pixel is our own. The wreath over the chest and its suit are drawn from
client/wreaths/WreathSuitMesh, not from a texture.

Run from the repo root: python tools/gen_sigil_wreaths.py [preview.png]
"""
import json
import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw

POWERS = Path("src/main/resources/assets/jaymospowers")
SPELLS = Path("kingdoms/src/main/resources/assets/jaymoskingdoms/textures/spell")

# each wreath's light, dark to white (WreathSuitMesh.LOOKS has the same), and the mark in its middle
WREATHS = {
    "verdant_resolve": (("0f3d1f", "2f9a4a", "7fe08a", "e8ffe2"), ["..44..", ".4334.", ".4..4.", "43.34.", "4.44.4", "444444"]),
    "azure_hope": (("0d3566", "2b86e0", "7cc6ff", "eafaff"), ["..44..", "..44..", ".4334.", "433334", "431134", ".4444."]),
    "crimson_wrath": (("5a0d08", "d8321f", "ff9a3a", "fff3c4"), ["..4...", "..44..", ".444.4", "443344", "43..34", ".4444."]),
    "amber_dread": (("5c4300", "e8b41c", "ffe66b", "fffff0"), ["...44.", "..44..", ".4444.", "..44..", ".44...", ".4...."]),
    "ochre_avarice": (("4d1503", "c2500f", "ff8a3c", "ffe0bd"), ["4....4", "44..44", ".4444.", ".4334.", "..44..", "..44.."]),
    "indigo_mercy": (("1c1f66", "5560e6", "a5b0ff", "f3f4ff"), [".4444.", "4....4", "4.44.4", "4.4..4", "4..44.", ".4...."]),
    "violet_devotion": (("3a1a63", "9a55e0", "d3a8ff", "fbf3ff"), ["4.44.4", ".4444.", "443344", "443344", ".4444.", "4.44.4"]),
    "ashen_eclipse": (("101015", "3d3947", "8a8399", "e6defa"), [".4444.", "443.44", "4....4", "4....4", "44.344", ".4444."]),
    "starlight_dawn": (("8a7440", "e8cf8a", "fff2c9", "ffffff"), ["..44..", "4....4", "..44..", ".4444.", "444444", ".3333."]),
}


TAU = math.pi * 2


def unit(n):
    v = math.sin(n * 127.1 + 31.7) * 43758.5453
    return v - math.floor(v)


def border(wreath, r, a):
    """The tone (1-3, 0 for none) of a wreath's border r out from its middle at angle a: as WreathSuitMesh.border, over the chest."""
    def part(n):
        return a * n / TAU % 1.0
    if wreath == "verdant_resolve":
        l, off = part(11), abs(r - 9.2)
        return (3 if off < 0.6 else 1 if l < 0.4 else 2) if off < 2.7 * math.sin(math.pi * l) else 0
    if wreath == "crimson_wrath":
        top = 8.6 + 3.6 * (1 - part(10)) ** 1.4
        return (3 if r < 8.6 else 2 if r < top - 1.2 else 1) if 7.4 < r < top else 0
    if wreath == "amber_dread":
        off = abs(r - 7.4 - 4 * abs(part(9) * 2 - 1))
        return 3 if off < 0.85 else 1 if off < 1.6 else 0
    if wreath == "ochre_avarice":
        l, out = abs(part(12) - 0.5), math.floor(a * 12 / TAU) % 2 != 0
        if 8.1 < r < 9.7:
            return 2 if r < 8.9 else 1
        return 3 if l < 0.3 * min(1, max(0, (12.6 - r) / 3 if out else (r - 5.6) / 3)) and (r > 9) == out else 0
    if wreath == "indigo_mercy":
        l = part(3)
        return (3 if l > 0.7 else 2 if l > 0.35 else 1) if abs(r - 6.9 - 4.8 * l) < 1.5 * (0.35 + l * 0.75) else 0
    if wreath == "violet_devotion":
        third = math.pi / 3
        side, corner = (a + math.pi / 6) % third - math.pi / 6, abs(a % third - math.pi / 6)
        if 8 < r < 12.4 and corner * r < (12.6 - r) * 0.55:
            return 3
        return 2 if abs(r * math.cos(side) - 8.1) < 0.9 else 0
    if wreath == "ashen_eclipse":
        if r >= 9.6:
            return 1 if r < 9.6 + 3 * unit(math.floor(a * 26 / TAU) + 9) else 0
        return (3 if r < 8.5 else 2) if r > 7.6 and unit(math.floor(a * 9 / TAU) + 4) > 0.22 else 0
    out = math.floor(a * 16 / TAU) % 2 != 0
    if 7.4 < r < 8.7:
        return 3
    return 2 if 9.3 < r < (12.4 if out else 10.8) and abs(part(16) - 0.5) < 0.3 else 0


def woven(wreath, mark):
    """The 16x16 rows of a wreath: its border, brought down from the 25 cells it is over the chest, and mark in it."""
    if wreath == "azure_hope":
        return plaited(mark)
    rows = [["."] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            tones = []
            for i in range(5):
                for j in range(5):
                    dx, dy = (x - 8 + (i + 0.5) / 5) * 1.58, (y - 8 + (j + 0.5) / 5) * 1.58
                    tones.append(border(wreath, math.hypot(dx, dy), math.atan2(dy, dx) + math.pi))
            lit = [t for t in tones if t]
            if len(lit) >= 11:
                rows[y][x] = str(max(set(lit), key=lit.count))
    for y, row in enumerate(mark):
        for x, key in enumerate(row):
            if key != ".":
                rows[y + 5][x + 5] = key
    return ["".join(row) for row in rows]


def plaited(mark):
    """The 16x16 rows of a wreath of two plaited waves with mark in it."""
    rows = [["."] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            r, a = math.hypot(x - 7.5, y - 7.5), math.atan2(y - 7.5, x - 7.5)
            wave = 0.95 * math.sin(a * 6)
            if abs(r - 6.6 - wave) < 0.62:
                rows[y][x] = "4"
            elif abs(r - 6.6 + wave) < 0.72:
                rows[y][x] = "2"
    for y, row in enumerate(mark):
        for x, key in enumerate(row):
            if key != ".":
                rows[y + 5][x + 5] = key
    return ["".join(row) for row in rows]


ICON = {".": "0a1a30", "1": "143a6e", "2": "1f66b8", "3": "3ba4ff", "4": "8fd0ff", "5": "e2f6ff"}
ICONS = {
    # a falling drop with a cross of light in it
    "move_wreath_hope_mend": [
        "................", ".......22.......", "......2332......", "......2332......", ".....233332.....", ".....233332.....",
        "....23355332....", "....23355332....", "...2335555332...", "...2335555332...", "...2333553332...", "...2333553332...",
        "....23333332....", ".....222222.....", "................", "................",
    ],
    # a figure standing in a ring on the ground
    "move_wreath_hope_sanctuary": [
        "................", "................", ".......55.......", ".......55.......", "......4554......", ".....4.55.4.....",
        ".......55.......", ".......44.......", "....33344333....", "..33...44...33..", ".3....4..4....3.", ".3............3.",
        "..33........33..", "....33333333....", "................", "................",
    ],
    # a shot bent back off a curved wall of water
    "move_wreath_hope_ward": [
        "................", "...23...........", "....33..........", ".....34.....5...", ".....234...5....", "......34..5.....",
        "......345555555.", "......34..5.....", "......34...5....", "......34....5...", "......34........", ".....234........",
        ".....34.........", "....33..........", "...23...........", "................",
    ],
    # somebody in a suit of light, a sigil on the chest
    "move_wreath_suit": [
        "................", "......1111......", "......1111......", "......1111......", "....44411444....", "...4422222244...", "...4225555224...",
        "...4225225224...", "...4225555224...", "...44.2222.44...", "...33.3333.33...", "......2442......", "......2..2......", "......4..4......",
        ".....42..24.....", "................",
    ],
    # a blazing beam firing from a shoulder
    "move_wreath_beam": [
        "................", "................", "..111...........", "..111...........", "...11......3....", ".22245....443...", ".2224554444444..",
        ".22234555555555.", ".22234555555555.", ".222.4554444444.", ".222..44...43...", "..22........3...", "..22............", "..22............",
        "................", "................",
    ],
    # two bolts of light closing on a framed ship
    "move_wreath_bolt": [
        "........4444444.", ".............44.", "........4.....4.", ".........555..4.", "..........55..4.", "........5.55..4.", ".......44......4", "...3..45....4...",
        "...23454....4...", "..1234......4...", ".12343..........", ".2345...4444....", ".345.3..........", ".44.33..........", "...22...........", "..1.............",
    ],
    # somebody inside a ball of light, a blow breaking on it
    "move_wreath_shield": [
        "................", "....23333322....", "...3.......32...", "..3...111...32..", ".3....111....3.5", ".3....111....355", "2....44444...545", "2...4.444.4..4..",
        "2...4.444.4..4..", "2.....444....4..", "2.....4.4....45.", ".3....4.4...3.55", ".3....4.4...3..5", "..3........3....", "...3......3.....", "....2233322.....",
    ],
    # somebody thrown aside, a bolt going by where they were
    "move_wreath_slip": [
        "................", "..........11....", ".1........11....", "..1..1...4444...", "..1..1..4.44.4..", ".1.11.1.4.44.4..", "...11.....44....", "2222233344445555",
        "...11....4..4...", "..1..1...4..4...", "..1..1..4....4..", "................", "..3333333333....", "..........3.....", ".........3......", "................",
    ],
    # somebody, and a fainter one beside them the same
    "move_wreath_echo": [
        "................", "...44......22...", "...44......22...", "................", "..4444....2222..", ".4.44.4..2.22.2.", ".4.44.4..2.22.2.", ".4.44.4..2.22.2.",
        "...44......22...", "..4..4....2..2..", "..4..4....2..2..", "..4..4....2..2..", "................", "..5555.333.1111.", "......3...3.....", "................",
    ],
    # a wave going over
    "move_wreath_hope_cleanse": [
        "................", "............5...", "....4444....55..", "...455554.......", "..45333354..5...", "..4333..34......",
        ".43332...4......", ".43322..34...4..", ".4332..........4", "43332.......4...", "433322.....44..4", "4333322...4334.4",
        "43333332243333.3", "2333333333333332", "1222222222222221", "................",
    ],
}


# ---- the other eight's powers, drawn as shapes: 0 (the ground) to 5 (white) on 16x16 ----
class Pic:
    def __init__(self):
        self.img = Image.new("L", (16, 16), 0)
        self.d = ImageDraw.Draw(self.img)

    def line(self, tone, *at, w=1):
        self.d.line(at, fill=tone, width=w)
        return self

    def poly(self, tone, *at, edge=None):
        self.d.polygon(at, fill=tone, outline=edge if edge is not None else tone)
        return self

    def box(self, tone, x0, y0, x1, y1):
        self.d.rectangle((x0, y0, x1, y1), fill=tone)
        return self

    def oval(self, tone, x0, y0, x1, y1, fill=None):
        self.d.ellipse((x0, y0, x1, y1), outline=tone, fill=fill)
        return self

    def arc(self, tone, x0, y0, x1, y1, a, b):
        self.d.arc((x0, y0, x1, y1), a, b, fill=tone)
        return self

    def dots(self, tone, *at):
        for i in range(0, len(at), 2):
            self.img.putpixel((at[i], at[i + 1]), tone)
        return self

    def man(self, tone, x, y, tall=6):
        """Somebody small standing with their feet at x, y (two across)."""
        self.box(tone, x, y - tall + 1, x + 1, y - tall + 2)
        self.box(tone, x - 1, y - tall + 4, x + 2, y - tall + 4)
        self.box(tone, x, y - tall + 4, x + 1, y - 1)
        return self.dots(tone, x - (tall > 6), y, x + 1 + (tall > 6), y)


def skull(p, tone, x, y, eye=0):
    p.box(tone, x + 1, y, x + 5, y).box(tone, x, y + 1, x + 6, y + 4).box(tone, x + 1, y + 5, x + 5, y + 6)
    return p.box(eye, x + 1, y + 2, x + 2, y + 3).box(eye, x + 4, y + 2, x + 5, y + 3).dots(eye, x + 3, y + 4, x + 2, y + 6, x + 4, y + 6)


BOLT = (9, 1, 4, 8, 7, 8, 5, 14, 11, 6, 8, 6, 10, 1)
SHAPES = {
    "verdant_resolve": {
        # a shield of stone, cracked and whole; a boulder in flight; a dome over somebody; a fist on broken ground
        "resolve_steadfast": lambda p: p.poly(3, 3, 2, 12, 2, 12, 8, 7, 14, 3, 8, edge=4).poly(2, 8, 3, 11, 3, 11, 8, 8, 12).line(5, 7, 4, 7, 10).line(5, 5, 6, 10, 6),
        "resolve_blast": lambda p: p.line(2, 0, 4, 6, 6).line(2, 0, 11, 6, 10).line(1, 0, 8, 6, 8).line(3, 2, 6, 6, 7).poly(3, 8, 4, 12, 3, 14, 7, 13, 11, 9, 12, 6, 8, edge=4).poly(2, 10, 8, 12, 8, 11, 10, 9, 10).dots(5, 9, 5, 10, 5, 8, 6),
        "resolve_aegis": lambda p: p.d.pieslice((1, 2, 14, 21), 180, 360, fill=1, outline=4) or p.arc(3, 4, 2, 11, 21, 180, 360).line(3, 2, 8, 13, 8).man(5, 7, 12).line(4, 0, 12, 15, 12),
        "resolve_slam": lambda p: p.box(4, 5, 1, 10, 6).box(5, 5, 1, 10, 2).line(2, 7, 3, 7, 6).line(2, 9, 3, 9, 6).poly(3, 0, 14, 2, 9, 5, 14).poly(3, 10, 14, 13, 9, 15, 14).poly(2, 4, 14, 7, 10, 11, 14).line(5, 7, 8, 5, 11, 8, 12, 7, 15),
    },
    "crimson_wrath": {
        # a gout with a white heart; fire out all round; somebody running alight; a ball going off
        "wrath_plasma": lambda p: p.poly(2, 0, 15, 5, 5, 11, 1, 15, 5, 10, 11).poly(3, 3, 12, 7, 6, 11, 3, 13, 6, 9, 10).oval(5, 8, 4, 12, 8, fill=5).line(4, 4, 11, 8, 8),
        "wrath_eruption": lambda p: [p.poly(3 if k % 2 else 2, *[round(7.5 + r * math.cos(TAU * k / 10 + t)) if n == 0 else round(7.5 + r * math.sin(TAU * k / 10 + t)) for r, t in ((3, -0.4), (7.4, 0), (3, 0.4)) for n in (0, 1)]) for k in range(10)] and p.oval(4, 4, 4, 11, 11, fill=4).oval(5, 6, 6, 9, 9, fill=5),
        "wrath_charge": lambda p: p.line(2, 0, 4, 8, 4).line(3, 0, 7, 7, 7).line(2, 0, 10, 6, 10).line(3, 1, 13, 5, 12).box(5, 11, 2, 12, 3).line(5, 9, 5, 9, 9, w=3).line(4, 11, 6, 14, 5).line(4, 9, 9, 13, 11).line(4, 13, 11, 12, 14).line(4, 8, 9, 5, 12),
        "wrath_burst": lambda p: p.oval(2, 1, 1, 14, 14).oval(3, 3, 3, 12, 12, fill=2).oval(4, 5, 5, 10, 10, fill=4).box(5, 7, 7, 8, 8).dots(4, 0, 0, 15, 0, 0, 15, 15, 15, 2, 2, 13, 2, 2, 13, 13, 13),
    },
    "amber_dread": {
        # an open-mouthed face; bars; spikes; a bolt into an eye
        "dread_terror": lambda p: p.oval(3, 2, 1, 13, 14, fill=2).oval(5, 4, 4, 6, 7, fill=5).oval(5, 9, 4, 11, 7, fill=5).dots(0, 5, 6, 10, 6).oval(0, 6, 9, 9, 13, fill=0).dots(4, 0, 3, 15, 3, 0, 8, 15, 8, 0, 13, 15, 13),
        "dread_cage": lambda p: p.man(4, 7, 12, 7).line(3, 1, 2, 14, 2).line(3, 1, 13, 14, 13).line(5, 2, 2, 3, 6, 2, 9, 3, 13).line(5, 6, 2, 5, 5, 6, 10, 5, 13).line(5, 9, 2, 10, 6, 9, 9, 10, 13).line(5, 13, 2, 12, 5, 13, 10, 12, 13),
        "dread_spikes": lambda p: p.poly(2, 0, 14, 2, 6, 4, 14).poly(3, 4, 14, 7, 1, 10, 14).poly(2, 10, 14, 13, 5, 15, 14).line(5, 7, 1, 7, 9).line(4, 2, 6, 2, 11).line(4, 13, 5, 13, 11).line(4, 0, 15, 15, 15),
        "dread_sear": lambda p: p.poly(4, *BOLT).line(5, 9, 2, 6, 7).line(5, 9, 7, 6, 12).dots(3, 2, 10, 3, 12, 12, 9, 13, 12, 2, 13, 11, 13, 12, 14).dots(2, 1, 5, 13, 4),
    },
    "ochre_avarice": {
        # things drawn into a hand; a hand in a purse; two crowned echoes; a hook on a rope
        "avarice_covet": lambda p: p.oval(5, 1, 1, 4, 4, fill=4).oval(5, 11, 0, 14, 3, fill=4).oval(5, 6, 3, 9, 6, fill=4).line(2, 3, 6, 5, 9).line(2, 12, 5, 10, 9).line(2, 7, 8, 7, 9).poly(3, 2, 11, 13, 11, 11, 15, 4, 15).line(4, 2, 10, 2, 12).line(4, 13, 10, 13, 12).line(4, 5, 11, 10, 11),
        "avarice_plunder": lambda p: p.oval(3, 2, 5, 13, 15, fill=2).line(3, 5, 4, 10, 4).box(4, 5, 5, 10, 5).line(5, 9, 0, 9, 8, w=2).line(5, 7, 8, 11, 8).dots(5, 7, 9, 7, 10, 9, 10, 9, 9, 11, 9, 11, 10).oval(4, 5, 11, 8, 14, fill=5),
        "avarice_hoard": lambda p: p.man(3, 3, 14, 9).man(3, 11, 14, 9).box(5, 2, 4, 5, 5).dots(5, 2, 3, 5, 3).box(5, 10, 4, 13, 5).dots(5, 10, 3, 13, 3).line(4, 7, 2, 7, 13).line(4, 6, 11, 9, 11).line(5, 8, 2, 8, 10),
        "avarice_grasp": lambda p: p.line(3, 0, 15, 4, 11, 5, 9, 9, 7, w=2).line(4, 1, 14, 5, 10).arc(5, 7, 1, 14, 8, 200, 80).line(5, 10, 8, 8, 9).line(5, 7, 4, 7, 6).line(5, 7, 6, 9, 6),
    },
    "indigo_mercy": {
        # gone from one place to another; two arrows round; a hand under somebody; a heart in the wind
        "mercy_blink": lambda p: p.man(2, 2, 13, 8).man(5, 11, 13, 8).line(3, 5, 5, 8, 5).line(4, 5, 8, 8, 8).line(3, 5, 11, 8, 11).dots(1, 1, 4, 5, 13),
        "mercy_exchange": lambda p: p.line(5, 2, 4, 11, 4, w=2).poly(5, 10, 0, 14, 4, 10, 8).line(3, 4, 11, 13, 11, w=2).poly(3, 5, 7, 1, 11, 5, 15).dots(4, 2, 1, 4, 1, 11, 14, 13, 14),
        "mercy_rescue": lambda p: p.man(5, 7, 9, 8).line(2, 3, 2, 3, 8).line(2, 12, 2, 12, 8).dots(3, 2, 3, 4, 3, 11, 3, 13, 3).poly(3, 1, 11, 13, 11, 14, 9, 14, 13, 11, 15, 4, 15).line(4, 1, 11, 13, 11).line(4, 14, 9, 14, 11),
        "mercy_solace": lambda p: p.oval(4, 3, 3, 7, 7, fill=4).oval(4, 8, 3, 12, 7, fill=4).poly(4, 3, 6, 12, 6, 8, 11, 7, 11).box(5, 4, 4, 5, 5).arc(3, 0, 1, 15, 14, 60, 170).arc(2, 0, 0, 15, 15, 240, 350),
    },
    "violet_devotion": {
        # somebody in a crystal; eyes on a leash; a shield with a star; two arms round a heart
        "devotion_crystal": lambda p: p.poly(2, 7, 0, 13, 4, 13, 11, 8, 15, 2, 11, 2, 4, edge=4).man(1, 7, 11, 7).line(4, 2, 4, 7, 6, 13, 4).line(3, 7, 6, 7, 15).line(5, 4, 5, 4, 10),
        "devotion_enthrall": lambda p: p.poly(3, 1, 1, 5, 4, 10, 4, 14, 1, 14, 8, 10, 13, 5, 13, 1, 8).box(5, 4, 6, 5, 7).box(5, 10, 6, 11, 7).line(1, 6, 11, 9, 11).line(5, 7, 0, 8, 2, 7, 4),
        "devotion_devotion": lambda p: p.poly(2, 2, 1, 13, 1, 13, 8, 8, 14, 7, 14, 2, 8, edge=4).line(5, 7, 3, 7, 10, w=2).line(5, 4, 6, 11, 6, w=2).dots(4, 5, 4, 10, 4, 5, 8, 10, 8),
        "devotion_embrace": lambda p: p.oval(5, 4, 4, 7, 7, fill=5).oval(5, 8, 4, 11, 7, fill=5).poly(5, 4, 6, 11, 6, 8, 10, 7, 10).arc(3, 0, 1, 15, 14, 20, 160).arc(4, 1, 1, 14, 12, 20, 160).line(3, 1, 4, 1, 9).line(3, 14, 4, 14, 9),
    },
    "ashen_eclipse": {
        # life running out of one into another; a hand out of a grave; a scythe; sheaves of souls cut; the sun put out
        "eclipse_drain": lambda p: skull(p, 4, 0, 1).line(5, 8, 5, 11, 6, 10, 9, 13, 11).line(3, 7, 7, 9, 9, 9, 12, 13, 13).oval(5, 12, 10, 15, 13, fill=4),
        "eclipse_rise": lambda p: p.line(5, 7, 5, 7, 12, w=3).line(5, 5, 2, 5, 6).line(5, 7, 1, 7, 5).line(5, 9, 2, 9, 5).line(4, 11, 4, 10, 7).poly(3, 0, 15, 3, 11, 12, 11, 15, 15).line(4, 3, 11, 12, 11).dots(2, 2, 14, 6, 13, 10, 14, 13, 14),
        "eclipse_reap": lambda p: p.line(3, 3, 15, 11, 2, w=2).arc(5, 0, 2, 17, 14, 180, 285).arc(5, 0, 1, 17, 13, 180, 285).arc(4, 1, 3, 17, 15, 185, 280),
        "eclipse_harvest": lambda p: p.arc(5, 0, 6, 15, 20, 190, 350).arc(4, 0, 7, 15, 21, 190, 350).line(4, 3, 1, 3, 5).line(4, 7, 0, 7, 4).line(4, 12, 1, 12, 5).dots(5, 3, 1, 7, 0, 12, 1).dots(3, 2, 3, 4, 3, 6, 2, 8, 2, 11, 3, 13, 3).line(3, 3, 10, 3, 14).line(3, 7, 9, 7, 13).line(3, 12, 10, 12, 14),
        "eclipse_dark": lambda p: [p.line(4 if k % 2 else 3, 7.5, 7.5, round(7.5 + 7.5 * math.cos(k * TAU / 8)), round(7.5 + 7.5 * math.sin(k * TAU / 8))) for k in range(8)] and p.oval(4, 2, 2, 13, 13, fill=4).oval(5, 3, 3, 12, 12, fill=5).oval(0, 4, 4, 12, 12, fill=0),
    },
    "starlight_dawn": {
        # a leaf of light; a ray down on one; a flower; a small sun; the sun over the edge of the world
        "dawn_life": lambda p: p.poly(4, 7, 1, 12, 6, 11, 11, 7, 14, 4, 11, 3, 6, edge=3).line(5, 7, 3, 7, 14).line(5, 7, 8, 10, 5).line(5, 7, 10, 4, 7),
        "dawn_purge": lambda p: p.poly(3, 5, 0, 10, 0, 12, 12, 3, 12).poly(4, 7, 0, 8, 0, 9, 12, 6, 12).man(5, 7, 13, 7).line(3, 1, 14, 14, 14).dots(4, 1, 11, 14, 11, 2, 8, 13, 8),
        "dawn_bloom": lambda p: p.line(2, 7, 9, 7, 15).line(2, 7, 13, 11, 11).line(2, 7, 14, 4, 12).oval(4, 6, 0, 9, 3, fill=4).oval(4, 6, 7, 9, 10, fill=4).oval(4, 2, 3, 5, 7, fill=4).oval(4, 10, 3, 13, 7, fill=4).box(5, 6, 4, 9, 6).box(3, 7, 5, 8, 5),
        "dawn_radiance": lambda p: [p.line(3 if k % 2 else 4, 7.5, 7.5, round(7.5 + 7.5 * math.cos(k * TAU / 12)), round(7.5 + 7.5 * math.sin(k * TAU / 12))) for k in range(12)] and p.oval(4, 4, 4, 11, 11, fill=5),
        "dawn_first": lambda p: [p.line(3 if k % 2 else 4, 7.5, 11, round(7.5 + 10 * math.cos(-k * math.pi / 8)), round(11 + 10 * math.sin(-k * math.pi / 8))) for k in range(1, 8)] and p.oval(5, 3, 6, 12, 15, fill=5).box(2, 0, 11, 15, 15).line(4, 0, 11, 15, 11).line(3, 3, 13, 12, 13),
    },
}


def mix(a, b, k):
    return bytes(round(x + (y - x) * k) for x, y in zip(bytes.fromhex(a), bytes.fromhex(b))).hex()


def shaped(draw, tones):
    pic = Pic()
    draw(pic)
    dark, mid, light, white = tones
    keys = [mix("000000", dark, 0.55), dark, mix(dark, mid, 0.55), mid, light, white]
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            img.putpixel((x, y), tuple(bytes.fromhex(keys[pic.img.getpixel((x, y))])) + (255,))
    return img


def paint(rows, colours):
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key in colours:
                img.putpixel((x, y), tuple(bytes.fromhex(colours[key])) + (255,))
    return img


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def main():
    drawn = []
    for name, (tones, mark) in WREATHS.items():
        drawn.append(paint(woven(name, mark), dict(zip("1234", tones))))
        drawn[-1].save(POWERS / "textures/item/bauble" / f"{name}.png")
        write(POWERS / "models/item" / f"{name}.json",
              {"parent": "minecraft:item/generated", "textures": {"layer0": f"jaymospowers:item/bauble/{name}"}})
        write(POWERS / "items" / f"{name}.json", {"model": {"type": "minecraft:model", "model": f"jaymospowers:item/{name}"}})
    for name, rows in ICONS.items():
        drawn.append(paint(rows, ICON))
        drawn[-1].save(SPELLS / f"{name}.png")
    for wreath, moves in SHAPES.items():
        for name, draw in moves.items():
            drawn.append(shaped(draw, WREATHS[wreath][0]))
            drawn[-1].save(SPELLS / f"move_wreath_{name}.png")
    if len(sys.argv) > 1:
        sheet = Image.new("RGBA", (12 * 104 + 8, (len(drawn) + 11) // 12 * 104 + 8), (139, 139, 139, 255))
        for i, img in enumerate(drawn):
            sheet.alpha_composite(img.resize((96, 96), Image.NEAREST), (8 + i % 12 * 104, 8 + i // 12 * 104))
        sheet.save(sys.argv[1])


if __name__ == "__main__":
    main()
