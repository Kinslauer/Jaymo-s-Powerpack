"""The tally wall (The Chamber-Worn's Years, CW1): white chamber stone scratched with tally marks, four strokes and a
fifth across, row on row. One 16x16 block texture, drawn so the rows run on from block to block."""
import random
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/jaymospowers/textures/block/tally_wall.png"
BASE = (226, 228, 230)
SCRATCH = (92, 96, 104)
SCRATCH_LIGHT = (150, 154, 160)


def main():
    rng = random.Random(1984)
    img = Image.new("RGB", (16, 16), BASE)
    px = img.load()
    # the stone: a faint mottle, as the chamber's white is
    for y in range(16):
        for x in range(16):
            d = rng.randint(-6, 5)
            px[x, y] = tuple(max(0, min(255, c + d)) for c in BASE)
    # two rows of tallies a block: a full group (four strokes, the fifth across) and the start of the next
    for top, left, strokes in ((1, 1, (4, 2)), (9, 4, (4, 1))):
        x0 = left
        for n, count in enumerate(strokes):
            height = 6
            for i in range(count):
                x = (x0 + i * 2) % 16
                for dy in range(height):
                    if rng.random() > 0.12:
                        px[x, (top + dy) % 16] = SCRATCH if dy not in (0, height - 1) else SCRATCH_LIGHT
            if count == 4:
                # the fifth, from low left to high right, across the four
                for step in range(9):
                    xx = (x0 - 1 + step) % 16
                    yy = (top + height - 1 - round(step * (height - 1) / 8)) % 16
                    px[xx, yy] = SCRATCH
            x0 += count * 2 + 3
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT)
    print(OUT)


if __name__ == "__main__":
    main()
