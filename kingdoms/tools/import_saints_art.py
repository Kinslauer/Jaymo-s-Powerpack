"""
Copies Saint's Dragons' own art and sounds for the lesser dragons into Kingdoms, unchanged (Leon Saint gave permission to
use them with credit, see kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/saints/CREDITS.txt and
docs/SaintsDragons-Plan.md). Only the dragon's model, its animations, its body textures and its sounds are taken: never the
unTied Games effects listed in the mod's CREDIT.md (they aren't Leon Saint's to give).

    git clone --depth 1 https://github.com/LilRicefield/saints-dragons <dir>
    python3 -I kingdoms/tools/import_saints_art.py <dir> stegonaut atroxiia varasuchus

Sylvestria and Ignivorus's hatchling came with Saint's Dragons 1.0.0: unpack that jar's assets/ to
<dir>/common/src/main/resources/assets and run it with "sylvestria ignivorus:young" (only the hatchling's model and animations).

Writes, for each species:
    geckolib/models/entity/saints/<species>.geo.json
    geckolib/animations/entity/saints/<species>.animation.json
    the same two for baby_<species>, where Saint made its hatchling a model of its own
    textures/entity/saints/<species>/<every png in its textures/entity/<species>/ folder>
    sounds/saints/<species>/<every ogg in its sounds/entity/<species>/ folder>
    sounds.json: Saint's events for the species (its keys starting "<species>_") as "saints.<key>", their volumes,
    pitches and ranges kept, pointed at the copies above
"""
import json
import os
import shutil
import sys

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "jaymoskingdoms")
# Effect sheets kept in the species' texture folders that are not body art (fire particles): not copied.
SKIP = ("fireparticle",)


def main():
	src = os.path.join(sys.argv[1], "common", "src", "main", "resources", "assets", "saintsdragons")
	for species in sys.argv[2:]:
		young(src, species.removesuffix(":young"))
		if species.endswith(":young"):
			continue
		copy(os.path.join(src, "geo", "entity", species, species + ".geo.json"),
			os.path.join(OUT, "geckolib", "models", "entity", "saints", species + ".geo.json"))
		copy(os.path.join(src, "animations", "entity", species, species + ".animation.json"),
			os.path.join(OUT, "geckolib", "animations", "entity", "saints", species + ".animation.json"))
		textures = os.path.join(src, "textures", "entity", species)
		for name in sorted(os.listdir(textures)):
			if name.endswith(".png") and not name.startswith(SKIP):
				copy(os.path.join(textures, name), os.path.join(OUT, "textures", "entity", "saints", species, name))
		sounds = os.path.join(src, "sounds", "entity", species)
		for name in sorted(os.listdir(sounds)):
			if name.endswith(".ogg"):
				copy(os.path.join(sounds, name), os.path.join(OUT, "sounds", "saints", species, name))
		events(src, species)


def young(src, species):
	"""Saint's own hatchling of {species}, where there is one: its model and animations (its textures are with the species')."""
	name = "baby_" + species
	if os.path.exists(os.path.join(src, "geo", "entity", species, name + ".geo.json")):
		copy(os.path.join(src, "geo", "entity", species, name + ".geo.json"),
			os.path.join(OUT, "geckolib", "models", "entity", "saints", name + ".geo.json"))
		copy(os.path.join(src, "animations", "entity", species, name + ".animation.json"),
			os.path.join(OUT, "geckolib", "animations", "entity", "saints", name + ".animation.json"))


def events(src, species):
	"""Saint's sound events for {species}, into our sounds.json as saints.<key> (kept tab-indented like the rest)."""
	with open(os.path.join(src, "sounds.json")) as f:
		theirs = json.load(f)
	path = os.path.join(OUT, "sounds.json")
	with open(path) as f:
		ours = json.load(f)
	for key, event in theirs.items():
		if not key.startswith(species + "_"):
			continue
		sounds = []
		for sound in event["sounds"]:
			sound = dict(sound) if isinstance(sound, dict) else {"name": sound}
			sound["name"] = sound["name"].replace("saintsdragons:entity/", "jaymoskingdoms:saints/")
			sounds.append(sound)
		ours["saints." + key] = {"sounds": sounds}
	with open(path, "w") as f:
		f.write(json.dumps(ours, indent="\t") + "\n")


def copy(source, dest):
	os.makedirs(os.path.dirname(dest), exist_ok=True)
	shutil.copyfile(source, dest)
	print(os.path.relpath(dest, OUT))


if __name__ == "__main__":
	main()
