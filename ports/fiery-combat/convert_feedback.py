"""Ports Fiery Combat's credited combat recordings and spark/ring flipbooks.

    python3 -I ports/fiery-combat/convert_feedback.py       (from the repo root; needs Pillow)

Source: fieryabyss's Fiery Combat add-on, used with the creator's permission (licenses/fiery-combat/CREDIT.md). Sounds
are copied without re-encoding. PAL/Minecraft's particle atlas needs separate sprites, so the 5-frame 8x8 parry/clash
and 8-frame 48x48 ring sheets are split into individual PNGs without resampling.
"""
import importlib.util
import os
import shutil
import tempfile
from pathlib import Path
from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "jaymospowers"


def addon():
    spec = importlib.util.spec_from_file_location("fiery_unpack", HERE / "unpack.py")
    unpack = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(unpack)
    out = tempfile.mkdtemp(prefix="fiery-feedback-")
    unpack.main(out)
    return Path(out) / "rp"


def split(source, target, prefix, frames, size):
    image = Image.open(source).convert("RGBA")
    assert image.size == (size * frames, size), (source, image.size)
    target.mkdir(parents=True, exist_ok=True)
    for frame in range(frames):
        image.crop((frame * size, 0, (frame + 1) * size, size)).save(target / f"{prefix}_{frame}.png")


def main():
    source = addon()
    sounds = source / "sounds" / "fiery"
    copied = 0
    for path in sounds.rglob("*.ogg"):
        out = ASSETS / "sounds" / "fiery" / path.relative_to(sounds)
        out.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(path, out)
        copied += 1
    particles = source / "textures" / "fiery" / "particle"
    textures = ASSETS / "textures" / "particle" / "fiery" / "particle"
    split(particles / "parry.png", textures, "parry", 5, 8)
    split(particles / "clash.png", textures, "clash", 5, 8)
    split(particles / "circle_48.png", textures, "ring", 8, 48)
    print(f"{copied} sounds and 18 particle frames written")


if __name__ == "__main__":
    main()
