"""Check the packaged Kingdoms and optional Naturalist hooks without starting a world."""
import json
import re
import struct
import subprocess
import sys
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
jar = max((ROOT / "build/libs").glob("jaymos-kingdoms-*.jar"), key=lambda f: f.stat().st_mtime)
if len(sys.argv) > 1:
    naturalist = Path(sys.argv[1])
else:
    version = re.search(r"maven.modrinth:naturalist:([a-zA-Z0-9]+)", (ROOT.parent / "build.gradle").read_text(encoding="utf8"))[1]
    cache = Path.home() / ".gradle/caches/modules-2/files-2.1/maven.modrinth/naturalist" / version
    naturalist = next(cache.glob("*/*.jar"))


def api(name, *methods):
    text = subprocess.check_output(["javap", "-p", "-classpath", str(naturalist), "com.crispytwig.naturalist." + name], text=True)
    for signature in methods:
        assert signature in text, (name, signature)


with ZipFile(jar) as mod, ZipFile(naturalist) as animals:
    for cls in ("CrabLegion", "ShorePost", "AnimalMeet", "AnimalBonds", "AnimalTowns", "ShapeMoves", "NaturalistWork", "client/ShorePaint"):
        assert "com/jaymoskingdoms/" + cls + ".class" in mod.namelist(), cls
    mixins = json.loads(mod.read("jaymoskingdoms.naturalist.mixins.json"))
    for mixin in ("CrabDanceMixin", "LocalRiderMixin"):
        assert mixin in mixins["mixins"]
        assert mixins["package"].replace(".", "/") + "/" + mixin + ".class" in mod.namelist()
    english = json.loads(mod.read("assets/jaymoskingdoms/lang/en_us.json"))
    count = 0
    for name in ("animal-bonds", "animal-meet", "animal-towns", "crab-legion", "riders"):
        source = RES / "assets/jaymoskingdoms/lang/parts" / (name + ".json")
        for key, value in json.loads(source.read_text(encoding="utf8")).items():
            assert english.get(key) == value, key
            count += 1
    for topic in ("race", "shore"):
        for i in range(3):
            assert f"crier.jaymoskingdoms.town.{topic}.{i}" in english
    for i in range(6):
        assert f"shore.jaymoskingdoms.name.{i}" in english
    overlay = mod.read("assets/jaymoskingdoms/textures/entity/shore_paint.png")
    original = animals.read("assets/naturalist/textures/entity/crab/blue_crab.png")
    assert struct.unpack(">II", overlay[16:24]) == (32, 32)
    assert overlay[16:24] == original[16:24]
    native = json.loads(animals.read("assets/naturalist/lang/en_us.json"))
    for species in "crab ostrich bird giraffe zebra elephant rat lion tiger rhino hippo butterfly vulture bear ant".split():
        assert "entity.naturalist." + species in native, species
    print(jar.name, count, "translation entries and crab overlay checked")

prefix = "world.entity.animal."
api(prefix + "crab.Crab", "boolean isJukeboxNearby()")
for animal in ("Giraffe", "Ostrich", "Elephant"):
    api(prefix + animal.lower() + "." + animal, "void travel(net.minecraft.world.phys.Vec3)")
for animal in ("Ostrich", "Elephant"):
    api(prefix + animal.lower() + "." + animal, "public void setSaddled(boolean)")
api(prefix + "rat.Rat", "public void tryAssignWorkstation(net.minecraft.core.BlockPos)",
    "public void setWorkstation(net.minecraft.core.BlockPos)", "public void setFollowingOwner(boolean)",
    "public net.minecraft.core.BlockPos getWorkstationPos()")
api("world.level.block.entity.AntHillBlockEntity", "public java.util.UUID getOwner()", "public net.minecraft.world.SimpleContainer getStorage()")
print(naturalist.name, "optional API targets checked")
