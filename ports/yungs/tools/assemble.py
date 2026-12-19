"""Copy YUNG's API + three mods (Common + Fabric merged) into ports/yungs/<sub>/src/main."""
import json, shutil, sys, re
from pathlib import Path
SRC = Path(sys.argv[1]); OUT = Path(sys.argv[2])
MODS = {"api": "YUNGs-API", "betterdungeons": "YUNGs-Better-Dungeons",
        "betteroceanmonuments": "YUNGs-Better-Ocean-Monuments", "yungsextras": "YUNGs-Extras"}
for sub, folder in MODS.items():
    dst = OUT / sub / "src" / "main"
    if dst.exists(): shutil.rmtree(dst)
    for side in ("Common", "Fabric"):
        s = SRC / folder / side / "src" / "main"
        for kind in ("java", "resources"):
            if (s / kind).exists():
                shutil.copytree(s / kind, dst / kind, dirs_exist_ok=True)
    res = dst / "resources"
    for drop in ("forge", "neoforge"):
        for p in list(res.glob(f"data/*/{drop}")): shutil.rmtree(p)
    shutil.copy(SRC / folder / "LICENSE", OUT / sub / "LICENSE")
    print(sub, sum(1 for _ in dst.rglob("*.java")), "java")
