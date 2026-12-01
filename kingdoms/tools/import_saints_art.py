"""
Copies Saint's Dragons' own art for the lesser dragons into Kingdoms, unchanged (Leon Saint gave permission to use it with
credit, see kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/saints/CREDITS.txt and
docs/SaintsDragons-Plan.md). Only the dragon's model, its animations and its body textures are taken: never the
unTied Games effects listed in the mod's CREDIT.md (they aren't Leon Saint's to give).

    git clone --depth 1 https://github.com/LilRicefield/saints-dragons <dir>
    python3 -I kingdoms/tools/import_saints_art.py <dir> stegonaut atroxiia varasuchus

Writes, for each species:
    geckolib/models/entity/saints/<species>.geo.json
    geckolib/animations/entity/saints/<species>.animation.json
    textures/entity/saints/<species>/<every png in its textures/entity/<species>/ folder>
"""
import os
import shutil
import sys

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "jaymoskingdoms")
# Effect sheets kept in the species' texture folders that are not body art (fire particles): not copied.
SKIP = ("fireparticle",)


def main():
	src = os.path.join(sys.argv[1], "common", "src", "main", "resources", "assets", "saintsdragons")
	for species in sys.argv[2:]:
		copy(os.path.join(src, "geo", "entity", species, species + ".geo.json"),
			os.path.join(OUT, "geckolib", "models", "entity", "saints", species + ".geo.json"))
		copy(os.path.join(src, "animations", "entity", species, species + ".animation.json"),
			os.path.join(OUT, "geckolib", "animations", "entity", "saints", species + ".animation.json"))
		textures = os.path.join(src, "textures", "entity", species)
		for name in sorted(os.listdir(textures)):
			if name.endswith(".png") and not name.startswith(SKIP):
				copy(os.path.join(textures, name), os.path.join(OUT, "textures", "entity", "saints", species, name))


def copy(source, dest):
	os.makedirs(os.path.dirname(dest), exist_ok=True)
	shutil.copyfile(source, dest)
	print(os.path.relpath(dest, OUT))


if __name__ == "__main__":
	main()
