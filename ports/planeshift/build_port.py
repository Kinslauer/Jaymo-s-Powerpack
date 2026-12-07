"""Build Jaymo's patched Planeshift: upstream.jar with src/ compiled over it and the version marked.

Run from the repo root with JDK 25's javac on PATH or JAVA_HOME set, after a Gradle build has filled ~/.gradle/caches
(it compiles against the game, Mixin and MixinExtras jars there):  python ports/planeshift/build_port.py
"""
import json
import os
import pathlib
import shutil
import subprocess
import sys
import tempfile
import zipfile

HERE = pathlib.Path(__file__).resolve().parent
UPSTREAM = HERE / "upstream.jar"
VERSION = "1.1.1+jaymo.1"
OUT = HERE / "dist" / "planeshift-1.1.1-jaymo.1.jar"
CACHES = pathlib.Path.home() / ".gradle" / "caches"
NEEDED = [
    "fabric-loom/minecraftMaven/net/minecraft/minecraft-common-deobf/26.3/minecraft-common-deobf-26.3.jar",
    "modules-2/files-2.1/io.github.llamalad7/mixinextras-fabric/*/*/mixinextras-fabric-*.jar",
    "modules-2/files-2.1/net.fabricmc/sponge-mixin/*/*/sponge-mixin-*.jar",
    "modules-2/files-2.1/org.jspecify/jspecify/*/*/jspecify-*.jar",
    "modules-2/files-2.1/it.unimi.dsi/fastutil/*/*/fastutil-*.jar",
]


def find(pattern):
    found = sorted(p for p in CACHES.glob(pattern) if not p.name.endswith("-sources.jar"))
    if not found:
        sys.exit(f"not in the Gradle cache: {pattern} (build the mod once first)")
    return found[-1]


def javac():
    home = os.environ.get("JAVA_HOME")
    if home and (pathlib.Path(home) / "bin" / "javac.exe").exists():
        return str(pathlib.Path(home) / "bin" / "javac.exe")
    if home and (pathlib.Path(home) / "bin" / "javac").exists():
        return str(pathlib.Path(home) / "bin" / "javac")
    return shutil.which("javac") or sys.exit("javac (JDK 25) not found")


def main():
    sources = sorted(str(p) for p in (HERE / "src").rglob("*.java"))
    classpath = os.pathsep.join([str(UPSTREAM)] + [str(find(p)) for p in NEEDED])
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run([javac(), "--release", "25", "-proc:none", "-nowarn", "-cp", classpath, "-d", classes] + sources,
                       check=True)
        compiled = {p.relative_to(classes).as_posix(): p.read_bytes() for p in pathlib.Path(classes).rglob("*.class")}
        OUT.parent.mkdir(exist_ok=True)
        with zipfile.ZipFile(UPSTREAM) as src, zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED) as dst:
            for info in src.infolist():
                data = src.read(info)
                if info.filename in compiled:
                    data = compiled.pop(info.filename)
                elif info.filename == "fabric.mod.json":
                    meta = json.loads(data)
                    meta["version"] = VERSION
                    data = (json.dumps(meta, indent="\t") + "\n").encode()
                dst.writestr(info, data)
            for name, data in compiled.items():
                dst.writestr(name, data)
    print(OUT)


if __name__ == "__main__":
    main()
