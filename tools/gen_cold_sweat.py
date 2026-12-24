"""Paints the art for the Cold Sweat picks (Andy, 2026-12-24): the Warmth and Ice Resistance status icons.

    python tools/gen_cold_sweat.py
        -> kitchen/src/main/resources/assets/jaymoskitchen/textures/mob_effect/{warmth,ice_resistance}.png

Our own pixel art, 18x18 like the game's effect icons: a dark outline round a few flat tones, lit from the top left.
"""
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "kitchen/src/main/resources/assets/jaymoskitchen/textures/mob_effect"


def paint(rows, palette):
    img = Image.new("RGBA", (18, 18), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), palette[ch])
    return img


# a flame curled over a glowing ember: warmth
WARMTH = [
    "..................",
    "........oo........",
    ".......oyo........",
    "......oyyo........",
    "......oyyyo.......",
    ".....oyyhyoo......",
    ".....oyhhyyo......",
    "....oyhhhhyo..o...",
    "....oyhhrhyyo.oo..",
    "...oyhhrrhhyooyo..",
    "...oyhrrrrhhyyyo..",
    "...oyhrrrrrhhhyo..",
    "...oyhhrrrrrhhyo..",
    "....oyhhrrrhhyo...",
    ".....oyhhhhhyo....",
    "......ooyyyoo.....",
    "........ooo.......",
    "..................",
]
WARM_PAL = {"o": (74, 30, 14, 255), "y": (247, 214, 92, 255), "h": (240, 150, 58, 255), "r": (196, 62, 34, 255)}

# a six-armed snowflake in a pale ring: the cold kept off
ICE = [
    "..................",
    "......oooooo......",
    "....oowwwwwwoo....",
    "...owwwwbwwwwwo...",
    "..owwbwwbwwbwwwo..",
    "..owwwbwbwbwwwwo..",
    ".owwbbbbbbbbbwwwo.",
    ".owwwwbbcbbwwwwwo.",
    ".owwwbbcccbbwwwwo.",
    ".owwwwbbcbbwwwwwo.",
    ".owwbbbbbbbbbwwwo.",
    "..owwwbwbwbwwwwo..",
    "..owwbwwbwwbwwwo..",
    "...owwwwbwwwwwo...",
    "....oowwwwwwoo....",
    "......oooooo......",
    "..................",
    "..................",
]
ICE_PAL = {"o": (28, 52, 82, 255), "w": (196, 232, 246, 255), "b": (92, 160, 214, 255), "c": (255, 255, 255, 255)}

if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    paint(WARMTH, WARM_PAL).save(OUT / "warmth.png")
    paint(ICE, ICE_PAL).save(OUT / "ice_resistance.png")
    print("wrote", OUT / "warmth.png", OUT / "ice_resistance.png")
