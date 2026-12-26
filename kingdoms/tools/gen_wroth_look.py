"""Draws what the Wroth has done to somebody born there, over their own skin (64x64, the humanoid layout, our own art): soot
under the eyes and up the hands (soot.png, drawn over the skin), and red cracks down the face and arms (cracks.png, glowing).

Run from the kingdoms project root: python3 tools/gen_wroth_look.py
"""
import os

from PIL import Image

OUT = "src/main/resources/assets/jaymoskingdoms/textures/entity/wroth/{}.png"
HOT, WARM, DIM = (255, 92, 48, 255), (206, 40, 24, 255), (120, 20, 16, 255)
SOOT = (18, 12, 16)
# the front of the head (8x8), of the right arm and of the left (4x12), and the arms' outer sides
FACE, RIGHT, LEFT, RIGHT_OUT, LEFT_OUT = (8, 8), (44, 20), (36, 52), (40, 20), (40, 52)


def main():
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    cracks, soot = Image.new("RGBA", (64, 64)), Image.new("RGBA", (64, 64))

    def crack(origin, points):
        for x, y, colour in points:
            cracks.putpixel((origin[0] + x, origin[1] + y), colour)

    crack(FACE, [(1, 5, WARM), (1, 6, DIM), (0, 7, DIM), (6, 3, DIM), (6, 5, HOT), (6, 6, WARM), (5, 7, DIM), (5, 1, DIM), (4, 0, DIM)])
    crack(RIGHT, [(1, 5, DIM), (1, 6, WARM), (2, 7, WARM), (2, 8, HOT), (1, 9, HOT), (1, 10, WARM), (3, 10, DIM), (2, 11, WARM)])
    crack(LEFT, [(2, 6, DIM), (2, 7, WARM), (1, 8, WARM), (1, 9, HOT), (2, 10, HOT), (0, 10, DIM), (1, 11, WARM)])
    crack(RIGHT_OUT, [(2, 7, DIM), (2, 8, WARM), (1, 9, WARM), (1, 10, DIM)])
    crack(LEFT_OUT, [(1, 6, DIM), (1, 7, WARM), (2, 8, WARM), (2, 9, DIM)])
    # soot: a band under the eyes, thinner round them
    for x in range(8):
        for y, deep in ((3, 60), (4, 95), (5, 130), (6, 60)):
            if (x, y) not in ((3, 6), (4, 6)):
                soot.putpixel((FACE[0] + x, FACE[1] + y), (*SOOT, deep if x not in (3, 4) else deep // 2))
    # and the hands, as if dipped: all four sides of each forearm
    for ox, oy in ((40, 20), (32, 52)):
        for x in range(16):
            for row, deep in ((6, 40), (7, 80), (8, 125), (9, 160), (10, 185), (11, 200)):
                if row > 7 or (x + row) % 2:
                    soot.putpixel((ox + x, oy + row), (*SOOT, deep))
    cracks.save(OUT.format("cracks"))
    soot.save(OUT.format("soot"))


if __name__ == "__main__":
    main()
