#!/usr/bin/env python3
"""Readies a checked-out version of the repo (argument 1) for filming: adds the task that gathers its jars, and points the
client code's real-time clocks (System.nanoTime, currentTimeMillis) at the game's own (net.minecraft.util.Util), which the
rig steps 50 ms a picture. Poses that ease over real time then run as in play, though software drawing is slow. Only ever run
on the throwaway checkout the films are built from, and the same on old and new."""
import pathlib
import sys

root = pathlib.Path(sys.argv[1])
here = pathlib.Path(__file__).resolve().parent
added = (here / "rig" / "mods.gradle").read_text(encoding="utf-8")
for project in (".", "kitchen", "kingdoms", "tinkering"):
    build = root / project / "build.gradle"
    build.write_text(build.read_text(encoding="utf-8") + "\n" + added, encoding="utf-8")
changed = 0
for project in (".", "kitchen", "kingdoms"):
    for file in (root / project / "src" / "client" / "java").rglob("*.java"):
        text = file.read_text(encoding="utf-8")
        new = text.replace("java.lang.System.nanoTime()", "System.nanoTime()").replace("System.nanoTime()", "net.minecraft.util.Util.getNanos()") \
            .replace("System.currentTimeMillis()", "net.minecraft.util.Util.getMillis()").replace("System::nanoTime", "net.minecraft.util.Util::getNanos")
        if new != text:
            file.write_text(new, encoding="utf-8")
            changed += 1
print(f"{changed} client files read the game's clock")
