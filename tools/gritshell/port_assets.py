"""Copies the Gritshell mod's art and sounds (MIT; art and animation by Rofoo, sounds by Kerdo) into Kingdoms and
Powers under our names. Only copies, and crops the swampy-heart sheet into single 9x9 sprites; nothing is repainted.

Usage: python3 tools/gritshell/port_assets.py <unzipped jar>/assets/dirtymonster
"""
import json
import shutil
import sys
from pathlib import Path

from PIL import Image

SRC = Path(sys.argv[1])
ROOT = Path(__file__).resolve().parents[2]
K = ROOT / "kingdoms/src/main/resources/assets/jaymoskingdoms"
P = ROOT / "src/main/resources/assets/jaymospowers"

TEX = {
    "entity/turtle/mud_turtle.png": "entity/gritshell/gritshell.png",
    "entity/turtle/mud_turtle_shell_crack_small.png": "entity/gritshell/gritshell_crack_small.png",
    "entity/turtle/mud_turtle_shell_crack_medium.png": "entity/gritshell/gritshell_crack_medium.png",
    "entity/turtle/mud_turtle_shell_crack_large.png": "entity/gritshell/gritshell_crack_large.png",
    "entity/turtle/layer/mud_turtle_eyes.png": "entity/gritshell/gritshell_eyes.png",
    "entity/turtle/layer/covered_mud_turtle.png": "entity/gritshell/gritshell_mud.png",
    "entity/turtle/legacy/turtle_legacy.png": "entity/gritshell/old_turtle.png",
    "entity/mud/mud.png": "entity/gritshell/mud_ball.png",
    "item/gritshell_scute.png": "item/gritshell_scute.png",
    "item/morning_star_core.png": "item/morning_star_core.png",
    "item/shell.png": "item/gritshell_shell.png",
    "block/morning_star_core.png": "block/morning_star_core.png",
    "painting/legacy_turtle.png": "painting/old_turtle.png",
    "gui/hud/muddy_slot.png": "gui/sprites/gritshell/muddy_slot_hud.png",
    "gui/container/muddy_slot.png": "gui/sprites/gritshell/muddy_slot.png",
    "gui/overlay/mud_outline.png": "gui/sprites/gritshell/mud_outline.png",
}
for stage in ("none", "small", "medium", "large"):
    TEX[f"misc/shell_crack_{stage}.png"] = f"entity/gritshell/shell_{stage}.png"
    TEX[f"models/armor/shell_armor_crack_{stage}.png"] = f"armor/gritshell_shell_{stage}.png"
PARTICLES = {"mud": 6, "mud_shard": 4, "slimy_smoke": 5, "dry_dust_smoke": 5, "shell_shard": 4, "mud_splash": 5}
POWERS_TEX = {
    "item/morning_star_in_hand.png": "item/morning_star_in_hand.png",
    "item/morning_star_in_inventory.png": "item/morning_star.png",
}
SOUNDS = ["bite", "dig", "hurt", "idle", "mud", "roar", "death", "shell_crack", "shell_equip", "shell_hit", "sniff", "spin", "step"]
POWERS_SOUNDS = ["chain", "chain_hit"]


def copy(src, dst):
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(src, dst)


def sound_files(name):
    files = sorted((SRC / "sounds").glob(f"{name}_[0-9].ogg"))
    return files or [SRC / "sounds" / f"{name}.ogg"]


def add_sounds(assets, ns, names, prefix):
    """Adds our entries to the end of sounds.json as text, leaving the rest of the file as it is."""
    path = assets / "sounds.json"
    text = path.read_text()
    table = json.loads(text)
    added = []
    for name in names:
        entries = []
        for f in sound_files(name):
            copy(f, assets / "sounds" / "gritshell" / f.name)
            entries.append(f"{ns}:gritshell/{f.stem}")
        key = f"{prefix}{name}"
        if key not in table:
            body = json.dumps({"sounds": entries, "subtitle": f"subtitles.{ns}.{key}"}, indent="\t").replace("\n", "\n\t")
            added.append(f'\t"{key}": {body}')
    if added:
        end = text.rstrip().rstrip("}").rstrip()
        path.write_text(end + ",\n" + ",\n".join(added) + "\n}\n")
    json.loads(path.read_text())

for s, d in TEX.items():
    copy(SRC / "textures" / s, K / "textures" / d)
for s, d in POWERS_TEX.items():
    copy(SRC / "textures" / s, P / "textures" / d)
for name, count in PARTICLES.items():
    frames = []
    for i in range(count):
        copy(SRC / f"textures/particle/{name}_{i}.png", K / f"textures/particle/gritshell_{name}_{i}.png")
        frames.append(f"jaymoskingdoms:gritshell_{name}_{i}")
    out = K / f"particles/gritshell_{name}.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps({"textures": frames}, indent=2) + "\n")
# the swampy heart sheets: full at (0,0), half at (9,0)
for sheet, suffix in (("swampy_heart", ""), ("swampy_heart_blink", "_blinking")):
    img = Image.open(SRC / f"textures/gui/hud/{sheet}.png").convert("RGBA")
    for part, box in (("full", (0, 0, 9, 9)), ("half", (9, 0, 18, 9))):
        out = K / f"textures/gui/sprites/gritshell/swampy_heart_{part}{suffix}.png"
        out.parent.mkdir(parents=True, exist_ok=True)
        img.crop(box).save(out)
add_sounds(K, "jaymoskingdoms", SOUNDS, "gritshell.")
add_sounds(P, "jaymospowers", POWERS_SOUNDS, "morning_star.")
print("done")
