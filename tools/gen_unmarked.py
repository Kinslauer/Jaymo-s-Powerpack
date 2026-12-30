"""The Unmarked wear a pale mask inside a wool hood. The silver at the throat bears no patron mark."""
from pathlib import Path
from PIL import Image
from clothing_check import PARTS, faces

OUT = Path(__file__).resolve().parents[1] / "kingdoms/src/main/resources/assets/jaymoskingdoms/skins/clothing/unmarked.png"
WOOL = ["14141e", "20202e", "2c2c3d", "3b3b4b", "525060"]
MASK = ["14131b", "706b70", "aaa09a", "d2c8bb", "eee4d2"]
SILVER = ["464351", "676877", "9497a3", "c0cad0", "edf1e9"]
HOOD = ["22333321", "23344321", "23433321", "23555521", "25055051", "25555551", "12555510", "01255100"]
DISC = ["..32..", ".4321.", ".3221.", "..11.."]


def draw():
    skin = Image.new("RGBA", (64, 64))
    for part, (base, outer, width, height, depth) in PARTS.items():
        for layer, corner in enumerate((base, outer)):
            if part == "head" and not layer:
                continue
            for side, (u, v, w, h) in faces(corner, width, height, depth).items():
                for y in range(h):
                    for x in range(w):
                        shade = 2 + (side in ("right", "top")) - (side in ("left", "bottom"))
                        shade += (x == 0) - (x == w - 1 or x == w // 2 and y > 3)
                        color = WOOL[shade]
                        if part == "head" and side == "front":
                            n = int(HOOD[y][x])
                            color = MASK[4 - (x >= 4) - (y >= 6) - (x == 6)] if n == 5 else WOOL[n]
                        elif layer and part != "head":
                            if side in ("top", "bottom"):
                                continue
                            if part == "body" and side == "front":
                                if y < 4 and 1 <= x <= 6 and DISC[y][x-1] != ".":
                                    color = SILVER[int(DISC[y][x-1])]
                                elif x in (3, 4) and y >= 4:
                                    continue
                                elif y == 7:
                                    color = WOOL[0]
                            elif "arm" in part:
                                if y > 8:
                                    continue
                                if y in (3, 8):
                                    color = WOOL[1] if y == 3 else SILVER[1]
                            elif "leg" in part:
                                if y > 5:
                                    continue
                                if y == 5:
                                    color = WOOL[1]
                            elif side == "back" and y == 11 - abs(3 - x):
                                color = WOOL[4]
                        elif "leg" in part and y > 6:
                            color = WOOL[0 if y == 11 else 1]
                        skin.putpixel((u+x, v+y), (*bytes.fromhex(color), 255))
    skin.save(OUT)


if __name__ == "__main__":
    draw()
