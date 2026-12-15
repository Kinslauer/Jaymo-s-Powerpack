#!/usr/bin/env python3
"""Brass implant art (Dege's implant picks, 2026-12-13): the five parts' item icons and the pieces drawn on the body.

    python3 tools/gen_implants.py

Each icon is two layers: layer0 the pale metal, tinted by the part's finish (brass, copper, black iron, gilt), and layer1
the dark iron, glass and steel that keep their own colours. The worn textures (textures/entity/implant/) are pale too and
tinted the same way. Hand-laid pixel maps, flat tones, no gradients (tools/art_audit.py).
"""
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/jaymospowers/textures"

TINTED = {"L": (240, 240, 240), "M": (200, 200, 200), "S": (150, 150, 150)}
OWN = {"O": (43, 37, 32), "I": (74, 74, 82), "G": (127, 212, 224), "W": (236, 252, 255), "B": (216, 224, 232), "b": (150, 160, 172)}

ICONS = {
    "spring_blades": [
        "................",
        ".............OO.",
        "............OBO.",
        "...........OBbO.",
        "..........OBbO..",
        ".........OBbO...",
        "....OOOOOBbO....",
        "...OLLLMOIO.....",
        "..OLLMMSOO......",
        ".OLMMSSOIO......",
        ".OMMSSIO.O......",
        "OLMSSIO.........",
        "OMSSIO..........",
        "OSSIO...........",
        "OOOO............",
        "................",
    ],
    "brass_eyepiece": [
        "................",
        "................",
        ".....OOOOOO.....",
        "....OLLLLLMO....",
        "...OLMOOOOMSO...",
        "...OLOGGGWOSO...",
        "..OOLOGGGGOSOO..",
        ".OIOLOGGGGOSOIO.",
        ".OIOMOGGGGOSOIO.",
        "..OOMOGGGGOSOO..",
        "...OMSOOOOSSO...",
        "...OMSSSSSSSO...",
        "....OSSSSSSO....",
        ".....OOOOOO.....",
        "................",
        "................",
    ],
    "wrist_mortar": [
        "................",
        "..........OOOO..",
        ".........OIIIIO.",
        ".........OIOOIO.",
        "........OIIOOIO.",
        ".......OLLOIIO..",
        "......OLLMMOO...",
        "....OOLLMMSO....",
        "...OLLLMMSSO....",
        "..OLLMMMSSIO....",
        ".OLMMMSSSIO.....",
        "OLMMSSSSIO......",
        "OMMSSSSIO.......",
        "OSSSIIIO........",
        ".OOOOOO.........",
        "................",
    ],
    "escapement": [
        "................",
        ".......OO.......",
        "....OO.OLO.OO...",
        "....OLOOLMOLSO..",
        ".....OLLMMMSO...",
        "..OOOLMOOOOMSOO.",
        "..OLLMOIWWIOMSO.",
        "...OLMOWIIIOSO..",
        "...OLMOIIIIOSO..",
        "..OLLMOIIIIOMSO.",
        "..OOOMSOOOOSSOO.",
        ".....OMSSSSSO...",
        "....OSOOSSOOSO..",
        "....OO.OSO.OO...",
        ".......OO.......",
        "................",
    ],
    "tuning_key": [
        "................",
        "...OOOO..OOOO...",
        "..OLLLLOOLLLMO..",
        "..OLMMMLLMMMSO..",
        "..OLMOOMMOOMSO..",
        "..OLMOOMMOOMSO..",
        "..OMMMMSSMMMSO..",
        "...OSSSOOSSSO...",
        "....OOOLMOOO....",
        "......OLMO......",
        "......OLMO......",
        "......OLMO......",
        ".....OLLMSO.....",
        ".....OMOOMO.....",
        ".....OMOOSO.....",
        ".....OOOOOO.....",
    ],
    "tail_graft": [
        "................",
        "..........OOO...",
        ".........OBWBO..",
        "........OBbO.O..",
        ".......OLLO.....",
        "......OLMMO.....",
        ".....OLMMSO.....",
        "....OLMSSO......",
        "...OOMSSO.......",
        "..OLLOSO........",
        ".OLMMSOO........",
        ".OMMSSIO........",
        ".OSSIIO.........",
        "..OIIO..........",
        "...OO...........",
        "................",
    ],
}


def png(path, rows):
    """Writes RGBA rows ((r, g, b, a) tuples) as a PNG."""
    h, w = len(rows), len(rows[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in rows)

    def chunk(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body) & 0xFFFFFFFF)

    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def layer(grid, palette):
    out = []
    for line in grid:
        assert len(line) == 16, line
        out.append([palette[c] + (255,) if c in palette else (0, 0, 0, 0) for c in line])
    return out


def worn(kind):
    """A 32x32 worn texture: riveted plate in three flat tones, each part its own pattern."""
    rows = []
    for y in range(32):
        row = []
        for x in range(32):
            c = "M"
            if kind == "spring_blades" and (x + y) % 6 == 0:
                c = "L"
            elif kind == "wrist_mortar" and y % 5 == 0:
                c = "S"
            elif kind == "tuning_key" and x % 4 == 0 and y % 4 == 0:
                c = "L"
            elif kind == "escapement" and (x % 3 == 0) != (y % 6 < 3):
                c = "S"
            elif kind == "tail_graft" and y % 4 == 0:
                c = "L" if x % 2 else "S"
            elif kind == "brass_eyepiece" and x < 8 and y < 6:
                c = "L" if (x + y) % 3 else "S"
            if x % 8 == 1 and y % 8 == 1:
                c = "L"
            elif x % 8 == 2 and y % 8 == 2:
                c = "S"
            if y % 16 == 15:
                c = "S"
            row.append(TINTED[c] + (255,))
        rows.append(row)
    return rows


def main():
    for name, grid in ICONS.items():
        png(ROOT / "item/implant" / f"{name}.png", layer(grid, TINTED))
        png(ROOT / "item/implant" / f"{name}_detail.png", layer(grid, OWN))
        png(ROOT / "entity/implant" / f"{name}.png", worn(name))


if __name__ == "__main__":
    main()
