#!/usr/bin/env python3
"""Turns Tinkers' Construct's NeoForge assets into the form Minecraft 26.3 on Fabric reads.

Tinkers' Construct keeps its textures, sounds, models and block states under
src/main/resources/assets/tconstruct and src/generated/resources/assets/tconstruct. Most of that is
read by 26.3 unchanged and is copied as it is. What 26.3 reads differently is rewritten:

* Every item needs an item definition (assets/tconstruct/items/<id>.json). One is written for each
  top level item model. NeoForge model loaders that drew items (tools, material parts, layered
  items, fluid containers, keyed items) become item model types in the definition, and their
  settings move from the model file to the definition. The model file keeps its parent, textures
  and display transforms.
* Models lose `loader` and `render_type` (26.3 picks the render layer from the texture), and
  NeoForge's built-in parents become the vanilla ones.
* Block models that change with the world around them (textures taken from another block, connected
  textures, tanks and windows showing a fluid, material blocks) are named in their block state with
  "fabric:type", and their settings move from the model file to the block state and the item
  definition. The shape a tank has in menus becomes a model of its own, `<model>_gui`.
* `forge:composite` models become one model per child, shown together by a multipart block state
  and a composite item definition.
* Per element colours and glow (`colors`) are written into the elements: glow as `light_emission`,
  a colour as a recoloured copy of the texture.
* A root `transform` that only moves the model is applied to the element positions.

Books (assets/tconstruct/book) and the debug folder are not copied.

Usage:
  python3 tools/convert_assets.py <TinkersConstruct checkout> <unpacked vanilla assets> [--out DIR]

<unpacked vanilla assets> is the folder holding assets/minecraft/models from the 26.3 client jar; it
is only read to follow model parents. Needs Pillow for the recoloured textures.
"""
from __future__ import annotations

import argparse
import json
import shutil
import sys
from collections import Counter
from pathlib import Path

from PIL import Image

NAMESPACE = "tconstruct"
SKIPPED_FOLDERS = {"book", "debug"}
# NeoForge's parents for flat items, and what 26.3 calls the same thing
PARENTS = {
    "forge:item/default": "minecraft:item/generated",
    "neoforge:item/default": "minecraft:item/generated",
    "forge:item/default-tool": "minecraft:item/handheld",
    "neoforge:item/default-tool": "minecraft:item/handheld",
}
# the same parents for models drawn by one of our item model types: display transforms only, as the vanilla ones
# would also ask for a layer0 texture these models do not have
FLAT_PARENTS = {"minecraft:item/generated": "mantle:item/default", "minecraft:item/handheld": "mantle:item/default_tool"}
FLAT_TYPES = {"tconstruct:tool", "tconstruct:material", "mantle:item_layer", "tconstruct:fluid_container", "mantle:fluid_container"}
# display context NeoForge let Tinkers add for thrown tools; the tool item model takes it as a setting instead
THROWN = "tconstruct:thrown"
# the other added display contexts, by the vanilla context each fell back to
# contexts Tinkers registered as showing large tools in their small form
SMALL_TOOL_CONTEXTS = {"tconstruct:melter", "tconstruct:casting_basin", "tconstruct:casting_table"}
DISPLAY_CONTEXTS = {"tconstruct:table": "none", "tconstruct:melter": "none", "tconstruct:casting_basin": "none", "tconstruct:casting_table": "fixed", "tconstruct:fluid_cannon": "fixed"}
# The upstream generated folder was last written before the soups, potion and powder snow fluids moved to Mantle.
# Fluid texture files for fluids Mantle now owns are left out, and textures that moved with them are renamed.
MOVED_FLUIDS = {"powdered_snow"}
MOVED_TEXTURES = {"tconstruct:fluid/food/stew/still": "mantle:fluid/stew_still", "tconstruct:fluid/food/stew/flowing": "mantle:fluid/stew_flowing"}
BUCKET_PARENTS = {"forge:item/bucket_drip", "neoforge:item/bucket_drip"}
# shared bucket model: the vanilla bucket plus the mask the fluid is drawn through
BUCKET_MODEL = "mantle:item/bucket_drip"
# loaders that are fully rewritten here, and the keys that leave the model file with them
CONVERTED = {
    "tconstruct:tool": ("parts", "large", "large_offset", "modifier_maps", "ammo", "overrides"),
    "tconstruct:material": ("offset",),
    "mantle:item_layer": ("layers",),
    "tconstruct:fluid_container": ("fluid", "flip_gas"),
    "mantle:fluid_container": ("fluid", "flip_gas"),
    "mantle:item_key": ("item_key", "extra_textures_key"),
    "forge:composite": ("children",),
    "mantle:colored_block": ("colors",),
    "mantle:connected": ("connection", "colors"),
    "mantle:retextured": ("retextured", "colors"),
    "tconstruct:fluid_texture": ("fluids", "retextured", "colors"),
    "tconstruct:tank": ("fluid", "gui", "render_fluid_in_model"),
    "tconstruct:gui": ("gui",),
    "tconstruct:material_block": ("material", "retextured"),
}
# data components named by keyed item models, where the name changed
COMPONENTS = {"tconstruct:slot": "tconstruct:modifier_slot"}
# colour a tinker's chest has before it is dyed
CHEST_COLOR = 0xFF407686 - (1 << 32)  # tint colours carry their alpha
TOOL_PROPERTIES = {"tconstruct:broken", "tconstruct:ammo", "tconstruct:charging", "tconstruct:charge", "tconstruct:cast"}


def full_id(name: str) -> str:
    return name if ":" in name else "minecraft:" + name


class Converter:
    def __init__(self, upstream: Path, vanilla: Path, out: Path):
        self.sources = [upstream / "src/main/resources/assets" / NAMESPACE, upstream / "src/generated/resources/assets" / NAMESPACE]
        self.vanilla = vanilla / "assets/minecraft"
        self.out = out / NAMESPACE
        self.models: dict[str, dict] = {}
        self.vanilla_models: dict[str, dict | None] = {}
        self.written: dict[str, dict] = {}
        self.report: Counter = Counter()
        self.notes: list[str] = []
        self.dropped_models: set[str] = set()
        self.parents: set[str] = set()

    # ---------- reading

    def files(self):
        """Every upstream file once, as (path below the namespace folder, file). The hand kept folder wins."""
        seen = set()
        for source in self.sources:
            for file in sorted(source.rglob("*")):
                if not file.is_file():
                    continue
                relative = file.relative_to(source)
                if relative.parts[0] in SKIPPED_FOLDERS or relative in seen:
                    continue
                seen.add(relative)
                yield relative, file

    def load_models(self):
        for relative, file in self.files():
            if relative.parts[0] == "models" and relative.suffix == ".json":
                self.models[NAMESPACE + ":" + relative.relative_to("models").with_suffix("").as_posix()] = json.loads(file.read_text(encoding="utf-8"))

    def model(self, model_id: str) -> dict | None:
        model_id = full_id(model_id)
        if model_id in self.models:
            return self.models[model_id]
        namespace, path = model_id.split(":", 1)
        if namespace != "minecraft":
            return None
        if model_id not in self.vanilla_models:
            file = self.vanilla / "models" / (path + ".json")
            self.vanilla_models[model_id] = json.loads(file.read_text(encoding="utf-8")) if file.is_file() else None
        return self.vanilla_models[model_id]

    def chain(self, model_id: str):
        """The model and its parents, nearest first."""
        seen = set()
        while model_id and model_id not in seen:
            seen.add(model_id)
            model = self.model(model_id)
            if model is None:
                return
            yield full_id(model_id), model
            model_id = model.get("parent")

    def loader(self, model_id: str) -> tuple[str | None, str | None, dict]:
        """The loader a model uses: its own, or the one of the nearest parent that names one. NeoForge takes
        the whole of the loader's settings from that one file."""
        for found, model in self.chain(model_id):
            if "loader" in model:
                return model["loader"], found, model
        return None, None, {}

    def elements(self, model_id: str) -> list | None:
        for _, model in self.chain(model_id):
            if "elements" in model:
                return json.loads(json.dumps(model["elements"]))
        return None

    def textures(self, model_id: str) -> dict:
        merged: dict[str, str] = {}
        for _, model in self.chain(model_id):
            for key, value in model.get("textures", {}).items():
                merged.setdefault(key, value)
        return merged

    def texture(self, model_id: str, name: str) -> str | None:
        """Follows a texture slot of a model to the texture it ends at."""
        textures = self.textures(model_id)
        for _ in range(16):
            value = textures.get(name)
            if value is None:
                return None
            if not value.startswith("#"):
                return full_id(value)
            name = value[1:]
        return None

    # ---------- writing

    def write_json(self, relative: str, data):
        file = self.out / relative
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")

    def write_model(self, model_id: str, data: dict):
        self.written[model_id] = data
        self.write_json("models/" + model_id.split(":", 1)[1] + ".json", data)

    # ---------- models

    def convert_models(self):
        for model_id, source in sorted(self.models.items()):
            if self.dropped(model_id):
                continue
            model = dict(source)
            loader = model.get("loader")
            if loader is None and self.loader(model_id)[0] == "forge:composite":
                # an item model that only pointed at a composite block model: its item definition names the children
                continue
            model.pop("render_type", None)
            if "parent" in model:
                parent = model["parent"]
                if parent in BUCKET_PARENTS:
                    # buckets share one model, named by their item definition
                    self.report["bucket models folded into " + BUCKET_MODEL] += 1
                    continue
                model["parent"] = self.flat_parent(model_id, parent)
            if THROWN in model.get("display", {}):
                model["display"] = {key: value for key, value in model["display"].items() if key != THROWN}
                if not model["display"]:
                    del model["display"]
            if loader in CONVERTED:
                model.pop("loader")
                for key in CONVERTED[loader]:
                    model.pop(key, None)
            elif loader is not None:
                self.notes.append(f"unknown loader {loader} in {model_id}")
            if loader in ("tconstruct:tank", "tconstruct:gui"):
                self.gui_model(model_id, source)
            if loader == "mantle:item_key":
                self.keyed_models(model_id, source)
                continue
            if loader == "forge:composite":
                self.composite_models(model_id, source)
                continue
            self.apply_colors(model_id, source, model)
            if loader == "mantle:connected":
                self.connected_textures(model_id, source, model)
            self.apply_transform(model_id, source, model)
            self.write_model(model_id, model)

    def flat_parent(self, model_id: str, parent: str) -> str:
        """Names the 26.3 parent of a flat item model: the vanilla one, or ours when every model built on this one
        is drawn by one of our item model types."""
        if parent not in PARENTS:
            return parent
        # templates are not drawn themselves: only items and models nothing else builds on count
        if not self.parents:
            self.parents = {full_id(model["parent"]) for model in self.models.values() if "parent" in model}
        prefix = NAMESPACE + ":item/"
        users = {
            self.loader(user)[0]
            for user in self.models
            if (user not in self.parents or user.startswith(prefix) and "/" not in user[len(prefix):]) and any(found == model_id for found, _ in self.chain(user))
        }
        if users <= FLAT_TYPES:
            return FLAT_PARENTS[PARENTS[parent]]
        if users & FLAT_TYPES:
            self.notes.append(f"{model_id} is the parent of both plain and custom drawn item models")
        return PARENTS[parent]

    def display(self, model_id: str, context: str):
        """A display entry of a model, its own or the nearest parent's."""
        for _, model in self.chain(model_id):
            if context in model.get("display", {}):
                return model["display"][context]
        return None

    def dropped(self, model_id: str) -> bool:
        """Models that 26.3 cannot show as they are: a parent upstream no longer has, or the spawn egg template
        vanilla removed (every spawn egg now has a texture of its own)."""
        for found, model in self.chain(model_id):
            parent = model.get("parent")
            if parent is None or parent in PARENTS or parent in BUCKET_PARENTS or full_id(parent).startswith("minecraft:builtin/"):
                return False
            if self.model(parent) is None:
                if model_id not in self.dropped_models:
                    self.dropped_models.add(model_id)
                    self.notes.append(f"dropped {model_id}: {found} has the parent {parent}, which does not exist")
                return True
        return False

    def keyed_models(self, model_id: str, source: dict):
        """A keyed item model shows one texture per value of a data component: one flat model per value."""
        parent = PARENTS.get(source.get("parent"), source.get("parent"))  # plain flat models, so the vanilla parent
        for key, texture in source["textures"].items():
            self.write_model(f"{model_id}/{key}", {"parent": parent, "textures": {"layer0": texture}})
        self.report["keyed item models split by value"] += 1

    def composite_models(self, model_id: str, source: dict):
        for name, child in source["children"].items():
            child = dict(child)
            child.pop("render_type", None)
            child.setdefault("textures", {}).setdefault("particle", source.get("textures", {}).get("particle", "#all"))
            self.write_model(f"{model_id}_{name}", child)
        self.report["composite models split into children"] += 1

    def apply_colors(self, model_id: str, source: dict, model: dict):
        colors = source.get("colors")
        if not colors or source.get("loader") not in ("mantle:colored_block", "mantle:connected"):
            return
        if not any("color" in entry or "luminosity" in entry for entry in colors):
            return
        elements = self.elements(model_id)
        if elements is None:
            self.notes.append(f"no elements to colour in {model_id}")
            return
        textures = model.setdefault("textures", {})
        for index, entry in enumerate(colors):
            if index >= len(elements):
                break
            element = elements[index]
            if entry.get("luminosity"):
                element["light_emission"] = entry["luminosity"]
                self.report["elements given light_emission"] += 1
            color = entry.get("color")
            if color and color.upper() not in ("FFFFFFFF", "FFFFFF"):
                for face in element.get("faces", {}).values():
                    slot = face["texture"].lstrip("#")
                    texture = self.texture(model_id, slot)
                    if texture is None:
                        self.notes.append(f"texture slot {slot} of {model_id} leads nowhere")
                        continue
                    tinted = self.tinted_texture(texture, color)
                    if tinted is None:
                        continue
                    textures[f"{slot}_tinted"] = tinted
                    face["texture"] = f"#{slot}_tinted"
                    if self.texture(model_id, "particle") == texture:
                        textures["particle"] = tinted
        model.pop("colors", None)
        model["elements"] = elements

    def tinted_texture(self, texture: str, color: str, name: str | None = None) -> str | None:
        """Writes a copy of a texture multiplied by an AARRGGBB (or RRGGBB) colour, and returns its name."""
        namespace, path = texture.split(":", 1)
        color = color.upper()
        if len(color) == 6:
            color = "FF" + color
        alpha, red, green, blue = (int(color[i:i + 2], 16) for i in (0, 2, 4, 6))
        if name is None:
            name = f"{path.replace('block/', 'block/tinted/', 1)}_{color[2:].lower()}"
        target = self.out / "textures" / (name + ".png")
        if not target.is_file():
            source = self.find_texture(namespace, path)
            if source is None:
                self.notes.append(f"texture {texture} to recolour was not found")
                return None
            image = Image.open(source).convert("RGBA")
            bands = image.split()
            scaled = [band.point(lambda value, by=by: value * by // 255) for band, by in zip(bands, (red, green, blue, alpha))]
            target.parent.mkdir(parents=True, exist_ok=True)
            Image.merge("RGBA", scaled).save(target)
            meta = source.with_name(source.name + ".mcmeta")
            if meta.is_file():
                shutil.copyfile(meta, target.with_name(target.name + ".mcmeta"))
            self.report["recoloured textures written"] += 1
        return f"{NAMESPACE}:{name}"

    def find_texture(self, namespace: str, path: str) -> Path | None:
        roots = [self.vanilla] if namespace == "minecraft" else self.sources if namespace == NAMESPACE else []
        for root in roots:
            file = root / "textures" / (path + ".png")
            if file.is_file():
                return file
        return None

    def apply_transform(self, model_id: str, source: dict, model: dict):
        transform = source.get("transform")
        if transform is None:
            return
        if not isinstance(transform, dict) or set(transform) != {"translation"}:
            self.notes.append(f"root transform of {model_id} is more than a move and was dropped")
            model.pop("transform", None)
            return
        elements = self.elements(model_id)
        if elements is None:
            self.notes.append(f"no elements to move in {model_id}")
            return
        move = [value * 16 for value in transform["translation"]]
        for element in elements:
            for key in ("from", "to"):
                element[key] = [number(a + b) for a, b in zip(element[key], move)]
            if "rotation" in element and "origin" in element["rotation"]:
                element["rotation"]["origin"] = [number(a + b) for a, b in zip(element["rotation"]["origin"], move)]
        model.pop("transform")
        model["elements"] = elements
        self.report["root transforms applied to elements"] += 1

    # ---------- item definitions

    def gui_model(self, model_id: str, source: dict):
        """The shape a tank has in menus becomes a model of its own, drawn with the textures of the tank."""
        gui = source.get("gui")
        if gui and "elements" in gui:
            self.write_model(f"{model_id}_gui", {"elements": gui["elements"]})
            self.report["menu shapes split off"] += 1

    def gui_shape(self, found: str, source: dict) -> str | None:
        """The model holding the shape a tank has in menus."""
        gui = source.get("gui")
        if not gui:
            return None
        return f"{found}_gui" if "elements" in gui else full_id(gui["parent"])

    def tinted_slots(self, model_id: str, name: str, model: dict) -> list[str]:
        """The recoloured slots of a converted model that stand for the given slot, directly or through others."""
        textures = self.textures(model_id)
        found = []
        for slot in sorted(model.get("textures", {})):
            if slot.endswith("_tinted"):
                source = slot.removesuffix("_tinted")
                for _ in range(16):
                    if source == name:
                        found.append(slot)
                        break
                    source = textures.get(source, "")
                    if not source.startswith("#"):
                        break
                    source = source[1:]
        return found

    def connected_textures(self, model_id: str, source: dict, model: dict):
        """Recoloured connected textures need their joined forms recoloured too."""
        for name in source["connection"]["textures"]:
            for slot in self.tinted_slots(model_id, name, model):
                tinted = model["textures"][slot]
                texture = self.texture(model_id, name)
                namespace, path = texture.split(":", 1)
                folder = self.find_texture(namespace, path).with_suffix("")
                for file in sorted(folder.glob("*.png")):
                    self.tinted_texture(f"{texture}/{file.stem}", tinted.rsplit("_", 1)[1], tinted.split(":", 1)[1] + "/" + file.stem)

    def uv_locked(self, source: dict) -> dict:
        """The elements whose texture stays put as the block turns, for a block state entry."""
        locked = [index for index, entry in enumerate(source.get("colors", [])) if entry.get("uvlock")]
        return {"uvlock_elements": locked} if locked else {}

    def item_model(self, model_id: str) -> dict:
        """The item model type and settings that draw a model the way its NeoForge loader did."""
        model_id = full_id(model_id)
        loader, found, source = self.loader(model_id)
        if loader == "tconstruct:tool":
            result = {"type": "tconstruct:tool", "model": model_id}
            for key in ("parts", "large", "large_offset", "modifier_maps"):
                if key in source:
                    result[key] = source[key]
            if "ammo" in source:
                ammo = dict(source["ammo"])
                if "key" in ammo:
                    ammo["component"] = ammo.pop("key")
                result["ammo"] = ammo
            thrown = self.display(model_id, THROWN)
            if thrown is not None:
                result["thrown"] = thrown
            return result
        if loader == "tconstruct:material":
            result = {"type": "tconstruct:material", "model": model_id}
            if "offset" in source:
                result["offset"] = source["offset"]
            return result
        if loader == "mantle:item_layer":
            result = {"type": "mantle:item_layer", "model": model_id}
            if "layers" in source:
                result["layers"] = source["layers"]
            return result
        if loader in ("tconstruct:fluid_container", "mantle:fluid_container"):
            bucket = source.get("parent") in BUCKET_PARENTS
            result = {"type": "mantle:fluid_container", "model": BUCKET_MODEL if bucket else model_id}
            for key in ("fluid", "flip_gas"):
                if key in source:
                    result[key] = source[key]
            return result
        if loader == "mantle:item_key":
            component = source["item_key"]
            cases = [{"when": key, "model": {"type": "minecraft:model", "model": f"{found}/{key}"}} for key in source["textures"] if key != "default"]
            return {
                "type": "minecraft:select",
                "property": "minecraft:component",
                "component": COMPONENTS.get(component, component),
                "cases": cases,
                "fallback": {"type": "minecraft:model", "model": f"{found}/default"},
            }
        if loader == "forge:composite":
            return {"type": "minecraft:composite", "models": [{"type": "minecraft:model", "model": f"{found}_{name}"} for name in source["children"]]}
        if loader in ("mantle:retextured", "tconstruct:material_block", "tconstruct:fluid_texture") and "retextured" in source:
            # the anvils are a material block model that is only ever retextured by block
            return {"type": "mantle:retextured", "model": model_id, "retextured": source["retextured"]}
        if loader == "tconstruct:material_block":
            return {"type": "tconstruct:material_block", "model": model_id, "material": source["material"]}
        if loader in ("tconstruct:tank", "tconstruct:gui"):
            result = {"type": "tconstruct:tank", "model": model_id}
            gui = self.gui_shape(found, source)
            if gui:
                result["gui"] = gui
            if "fluid" in source:
                result["fluid"] = source["fluid"]
            return result
        return {"type": "minecraft:model", "model": model_id}

    def item_definitions(self):
        prefix = NAMESPACE + ":item/"
        for model_id, source in sorted(self.models.items()):
            name = model_id[len(prefix):]
            if not model_id.startswith(prefix) or "/" in name or self.dropped(model_id):
                continue
            model = self.item_model(model_id)
            self.report["item definitions: " + model["type"]] += 1
            # 1.21.1 overrides are not passed on by parents, so only the item's own model is read for them
            overrides = source.get("overrides")
            if overrides:
                entries = []
                for override in overrides:
                    unknown = set(override["predicate"]) - TOOL_PROPERTIES
                    if unknown:
                        self.notes.append(f"{model_id} overrides on {sorted(unknown)}, which the tool model does not know")
                    entries.append({"predicate": override["predicate"], "model": self.item_model(override["model"])})
                model = {"type": "tconstruct:overrides", "overrides": entries, "fallback": model}
                self.report["item definitions with overrides"] += 1
            if name == "tinkers_chest":
                model["tints"] = [{"type": "minecraft:dye", "default": CHEST_COLOR}]
            if name == "modifier_crystal":
                model["tints"] = [{"type": "tconstruct:modifier_crystal"}]
            self.write_json(f"items/{name}.json", {"model": model})

    # ---------- block states

    def convert_variant(self, variant: dict) -> list[dict]:
        """A block state model entry, rewritten. Composite models come back as one entry per child."""
        loader, found, source = self.loader(variant["model"])
        if loader == "forge:composite":
            return [{**variant, "model": f"{found}_{name}"} for name in source["children"]]
        settings = None
        if loader == "tconstruct:fluid_texture":
            settings = {"fluids": source["fluids"], "retextured": source.get("retextured", []), **self.uv_locked(source)}
        elif loader in ("mantle:retextured", "tconstruct:material_block") and "retextured" in source:
            loader = "mantle:retextured"
            settings = {"retextured": source["retextured"], **self.uv_locked(source)}
        elif loader == "tconstruct:material_block":
            settings = {"material": source["material"]}
        elif loader == "tconstruct:tank":
            settings = {"fluid": source["fluid"]}
            if source.get("render_fluid_in_model"):
                settings["render_fluid_in_model"] = True
        elif loader == "mantle:connected":
            connection = source["connection"]
            model_id = full_id(variant["model"])
            textures = {}
            for name, kind in connection["textures"].items():
                for slot in self.tinted_slots(model_id, name, self.written.get(model_id, {})) or [name]:
                    textures[slot] = kind
            settings = {"connection": {**connection, "textures": textures}}
        if settings is not None:
            self.report["block state entries marked " + loader] += 1
            return [{"fabric:type": loader, **variant, **settings}]
        return [variant]

    def convert_blockstate(self, name: str, state: dict) -> dict:
        def entries(value):
            return value if isinstance(value, list) else [value]

        if "variants" in state:
            converted = {key: [self.convert_variant(entry) for entry in entries(value)] for key, value in state["variants"].items()}
            if all(len(parts) == 1 for options in converted.values() for parts in options):
                return {"variants": {key: unwrap([parts[0] for parts in options]) for key, options in converted.items()}}
            # a composite model: every child is drawn, which a block state can only say as multipart
            multipart = []
            for key, options in converted.items():
                if len(options) != 1:
                    self.notes.append(f"block state {name} mixes weighted and composite models, kept only the first")
                when = dict(pair.split("=", 1) for pair in key.split(",")) if key else None
                for part in options[0]:
                    multipart.append({"when": when, "apply": part} if when else {"apply": part})
            self.report["block states turned into multipart for composite models"] += 1
            return {"multipart": multipart}
        multipart = []
        for case in state.get("multipart", []):
            parts = [self.convert_variant(entry) for entry in entries(case["apply"])]
            if all(len(part) == 1 for part in parts):
                multipart.append({**case, "apply": unwrap([part[0] for part in parts])})
            else:
                for part in parts[0]:
                    multipart.append({**case, "apply": part})
        return {**state, "multipart": multipart}

    def item_list(self, data):
        """Lists of items shown on a block name the display context to show them in."""
        if isinstance(data, dict):
            converted = {key: DISPLAY_CONTEXTS.get(value, value) if key == "transform" and isinstance(value, str) else self.item_list(value) for key, value in data.items()}
            if data.get("transform") in SMALL_TOOL_CONTEXTS:
                converted["small_tools"] = True
            return converted
        if isinstance(data, list):
            return [self.item_list(value) for value in data]
        return data

    # ---------- everything

    def run(self):
        self.load_models()
        for folder in ("models", "items", "blockstates", "mantle"):
            shutil.rmtree(self.out / folder, ignore_errors=True)
        states = {}
        for relative, file in self.files():
            top = relative.parts[0]
            if top == "models":
                continue
            if top == "blockstates":
                if relative.stem.endswith("_frame"):
                    # item frames are entities; the models these files name are not in the upstream branch
                    self.report["block states skipped (fancy item frames)"] += 1
                    continue
                # these name texture slots of the converted models, so the models go first
                states[relative] = json.loads(file.read_text(encoding="utf-8"))
                continue
            target = self.out / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            if relative.parts[:2] == ("mantle", "fluid_texture"):
                if relative.stem in MOVED_FLUIDS or (self.out.parent / "mantle" / relative).is_file():
                    self.report["fluid texture files left to Mantle"] += 1
                    continue
                text = file.read_text(encoding="utf-8")
                for old, new in MOVED_TEXTURES.items():
                    text = text.replace(f'"{old}"', f'"{new}"')
                target.write_text(text, encoding="utf-8")
            elif relative.parts[:3] == ("mantle", "model", "item_lists"):
                target.write_text(json.dumps(self.item_list(json.loads(file.read_text(encoding="utf-8"))), indent=2) + "\n", encoding="utf-8")
            else:
                shutil.copyfile(file, target)
            self.report[f"copied: {top if len(relative.parts) > 1 else 'top level files'}"] += 1
        self.convert_models()
        for relative, state in states.items():
            self.write_json(relative.as_posix(), self.convert_blockstate(relative.stem, state))
            self.report["block states"] += 1
        self.item_definitions()
        self.report["models written"] = len(self.written)
        self.check()

    def check(self):
        """Every model named by a written model, item definition or block state must exist."""
        def known(model_id: str) -> bool:
            model_id = full_id(model_id)
            return model_id in self.written or model_id == BUCKET_MODEL or model_id in FLAT_PARENTS.values() or model_id.startswith("minecraft:builtin/") or self.model(model_id) is not None and not model_id.startswith(NAMESPACE + ":")

        for model_id, model in self.written.items():
            parent = model.get("parent")
            if parent and not known(parent):
                self.notes.append(f"{model_id} has the missing parent {parent}")
        for folder, key in (("items", "model"), ("blockstates", "model")):
            for file in sorted((self.out / folder).rglob("*.json")):
                for value in strings(json.loads(file.read_text(encoding="utf-8")), key):
                    if not known(value):
                        self.notes.append(f"{folder}/{file.name} names the missing model {value}")


def strings(data, key: str):
    """Every string stored under the given key anywhere in a JSON value."""
    if isinstance(data, dict):
        for name, value in data.items():
            if name == key and isinstance(value, str):
                yield value
            else:
                yield from strings(value, key)
    elif isinstance(data, list):
        for value in data:
            yield from strings(value, key)


def unwrap(values: list):
    return values[0] if len(values) == 1 else values


def number(value: float):
    return int(value) if float(value).is_integer() else value


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("upstream", type=Path, help="TinkersConstruct checkout")
    parser.add_argument("vanilla", type=Path, help="folder holding assets/minecraft from the 26.3 client jar")
    parser.add_argument("--out", type=Path, default=Path(__file__).resolve().parent.parent / "src/main/resources/assets", help="assets folder to write into")
    arguments = parser.parse_args()
    converter = Converter(arguments.upstream, arguments.vanilla, arguments.out)
    converter.run()
    for line, count in sorted(converter.report.items()):
        print(f"{count:6d}  {line}")
    for note in converter.notes:
        print("NOTE:", note)
    return 1 if converter.notes else 0


if __name__ == "__main__":
    sys.exit(main())
