#!/usr/bin/env python3
"""
Convert Bedrock .mcstructure (little-endian NBT) files into Java Minecraft structure template .nbt files
(gzipped big-endian NBT), translating Bedrock block names and states to Java 26.3 and mapping Chimera's Knights
custom blocks to Jaymo's Kingdoms' Blossom blocks.

Can read either a standalone .mcstructure file or directly from an .mcaddon zip archive without extracting raw
Bedrock files into the repository.

Usage:
    python tools/mcstructure_to_nbt.py input.mcstructure output.nbt [--keep-air] [--banner-color red]
    python tools/mcstructure_to_nbt.py --zip Chims_Knights_updated.mcaddon --entry BP/structures/fir_tree_01.mcstructure output.nbt
"""
import argparse
import gzip
import os
import struct
import zipfile

DATA_VERSION = 4189

# ---- Little-endian Bedrock NBT reader ----

def read_le_nbt(data: bytes) -> dict:
    pos = 0

    def u8():
        nonlocal pos
        v = data[pos]
        pos += 1
        return v

    def i16():
        nonlocal pos
        v = struct.unpack_from("<h", data, pos)[0]
        pos += 2
        return v

    def i32():
        nonlocal pos
        v = struct.unpack_from("<i", data, pos)[0]
        pos += 4
        return v

    def i64():
        nonlocal pos
        v = struct.unpack_from("<q", data, pos)[0]
        pos += 8
        return v

    def f32():
        nonlocal pos
        v = struct.unpack_from("<f", data, pos)[0]
        pos += 4
        return v

    def f64():
        nonlocal pos
        v = struct.unpack_from("<d", data, pos)[0]
        pos += 8
        return v

    def string():
        nonlocal pos
        n = struct.unpack_from("<H", data, pos)[0]
        pos += 2
        s = data[pos:pos + n].decode("utf-8", "replace")
        pos += n
        return s

    def payload(tid):
        nonlocal pos
        if tid == 1:
            return u8()
        if tid == 2:
            return i16()
        if tid == 3:
            return i32()
        if tid == 4:
            return i64()
        if tid == 5:
            return f32()
        if tid == 6:
            return f64()
        if tid == 7:
            n = i32()
            v = data[pos:pos + n]
            pos += n
            return v
        if tid == 8:
            return string()
        if tid == 9:
            et = u8()
            n = i32()
            return [payload(et) for _ in range(n)]
        if tid == 10:
            d = {}
            while True:
                t = u8()
                if t == 0:
                    break
                k = string()
                d[k] = payload(t)
            return d
        if tid == 11:
            n = i32()
            v = list(struct.unpack_from(f"<{n}i", data, pos))
            pos += 4 * n
            return v
        if tid == 12:
            n = i32()
            v = list(struct.unpack_from(f"<{n}q", data, pos))
            pos += 8 * n
            return v
        raise ValueError(f"Unknown NBT tag {tid} at {pos}")

    t = u8()
    if t != 10:
        raise ValueError(f"Expected root compound tag (10), got {t}")
    _ = string()
    return payload(10)


# ---- Big-endian Java NBT writer ----

TAG_END = 0
TAG_BYTE = 1
TAG_SHORT = 2
TAG_INT = 3
TAG_LONG = 4
TAG_FLOAT = 5
TAG_DOUBLE = 6
TAG_BYTE_ARRAY = 7
TAG_STRING = 8
TAG_LIST = 9
TAG_COMPOUND = 10
TAG_INT_ARRAY = 11
TAG_LONG_ARRAY = 12


def _be_str(s: str) -> bytes:
    b = s.encode("utf-8")
    return struct.pack(">H", len(b)) + b


def _write_tag(buf: bytearray, tid: int, val):
    if tid == TAG_BYTE:
        buf.extend(struct.pack(">b", val))
    elif tid == TAG_SHORT:
        buf.extend(struct.pack(">h", val))
    elif tid == TAG_INT:
        buf.extend(struct.pack(">i", val))
    elif tid == TAG_LONG:
        buf.extend(struct.pack(">q", val))
    elif tid == TAG_FLOAT:
        buf.extend(struct.pack(">f", val))
    elif tid == TAG_DOUBLE:
        buf.extend(struct.pack(">d", val))
    elif tid == TAG_STRING:
        buf.extend(_be_str(val))
    elif tid == TAG_LIST:
        et, items = val
        buf.append(et)
        buf.extend(struct.pack(">i", len(items)))
        for item in items:
            _write_tag(buf, et, item)
    elif tid == TAG_COMPOUND:
        for k, (vt, vv) in val.items():
            buf.append(vt)
            buf.extend(_be_str(k))
            _write_tag(buf, vt, vv)
        buf.append(TAG_END)
    else:
        raise ValueError(f"Unsupported write tag {tid}")


def write_java_nbt(root: dict) -> bytes:
    buf = bytearray()
    buf.append(TAG_COMPOUND)
    buf.extend(_be_str(""))
    _write_tag(buf, TAG_COMPOUND, root)
    return gzip.compress(bytes(buf))


# ---- Block translation (Bedrock -> Java 26.3 + Jaymo's Kingdoms) ----

STAIR_DIRS = {0: "east", 1: "west", 2: "south", 3: "north"}
DOOR_DIRS = {0: "east", 1: "south", 2: "west", 3: "north"}
TRAPDOOR_DIRS = {0: "east", 1: "west", 2: "south", 3: "north"}
CARDINAL_2 = {0: "south", 1: "west", 2: "north", 3: "east"}
FACING_6 = {0: "down", 1: "up", 2: "north", 3: "south", 4: "west", 5: "east"}
TORCH_DIRS = {1: "east", 2: "west", 3: "south", 4: "north", 5: "up"}

SKIP_BLOCKS = {
    "minecraft:structure_block",
    "minecraft:structure_void",
    "minecraft:frame",
    "minecraft:glow_frame",
    "knights:kabuto_red_display",
    "knights:kabuto_red_horned_display",
    "knights:sandogasa_display",
    "knights:straw_display",
    "knights:toroigasa_display",
}

DIRECT_RENAMES = {
    "minecraft:grass_path": "minecraft:dirt_path",
    "minecraft:dirt_with_roots": "minecraft:rooted_dirt",
    "minecraft:normal_stone_slab": "minecraft:stone_slab",
    "minecraft:normal_stone_stairs": "minecraft:stone_stairs",
    "minecraft:stone_stairs": "minecraft:cobblestone_stairs",
    "minecraft:darkoak_wall_sign": "minecraft:dark_oak_wall_sign",
    "minecraft:noteblock": "minecraft:note_block",
    "minecraft:reeds": "minecraft:sugar_cane",
    "minecraft:waterlily": "minecraft:lily_pad",
    "minecraft:web": "minecraft:cobweb",
    "minecraft:trapdoor": "minecraft:oak_trapdoor",
    "minecraft:bed": "minecraft:red_bed",
    "minecraft:straw_bed": "minecraft:yellow_bed",
    "minecraft:poplar_log": "jaymoskingdoms:fir_log",
    "minecraft:red_poplar_leaves": "jaymoskingdoms:maple_leaves",
    "minecraft:yellow_poplar_leaves": "jaymoskingdoms:ginkgo_leaves",
    "minecraft:orange_poplar_leaves": "jaymoskingdoms:ginkgo_leaves",
    # Chimera's Knights custom blocks -> Jaymo's Kingdoms
    "knights:fir_log": "jaymoskingdoms:fir_log",
    "knights:fir_wood": "jaymoskingdoms:fir_wood",
    "knights:stripped_fir_log": "jaymoskingdoms:stripped_fir_log",
    "knights:stripped_fir_wood": "jaymoskingdoms:stripped_fir_wood",
    "knights:fir_planks": "jaymoskingdoms:fir_planks",
    "knights:fir_slab": "jaymoskingdoms:fir_slab",
    "knights:fir_stairs": "jaymoskingdoms:fir_stairs",
    "knights:fir_fence": "jaymoskingdoms:fir_fence",
    "knights:fir_gate": "jaymoskingdoms:fir_fence_gate",
    "knights:fir_door": "jaymoskingdoms:fir_door",
    "knights:fir_door_bottom": "jaymoskingdoms:fir_door",
    "knights:fir_door_top": "jaymoskingdoms:fir_door",
    "knights:dark_bamboo": "jaymoskingdoms:dark_bamboo",
    "knights:pampas_grass_short": "jaymoskingdoms:pampas_grass",
    "knights:pampas_grass_tall": "jaymoskingdoms:tall_pampas_grass",
    "knights:red_spider_lily": "jaymoskingdoms:red_spider_lily",
    "knights:stone_lantern": "jaymoskingdoms:stone_lantern",
    "knights:cracked_stone_lantern": "jaymoskingdoms:stone_lantern",
    "knights:mossy_stone_lantern": "jaymoskingdoms:stone_lantern",
    "knights:tall_stone_lantern": "jaymoskingdoms:stone_lantern",
    "knights:tall_cracked_stone_lantern": "jaymoskingdoms:stone_lantern",
    "knights:tall_mossy_stone_lantern": "jaymoskingdoms:stone_lantern",
}


def _bool_str(v) -> str:
    return "true" if v else "false"


def translate_block(bedrock_name: str, states: dict, banner_color: str = "red", persistent_leaves: bool = True,
                    keep_jigsaw: bool = False):
    """Return (java_block_id, {prop: str}) or None to omit/skip."""
    if bedrock_name in SKIP_BLOCKS:
        return None
    if bedrock_name == "minecraft:jigsaw" and not keep_jigsaw:
        return None

    props = {}
    name = bedrock_name

    # Banners
    if name == "minecraft:standing_banner":
        name = f"minecraft:{banner_color}_banner"
        if "ground_sign_direction" in states:
            props["rotation"] = str(int(states["ground_sign_direction"]) & 15)
        return name, props
    if name == "minecraft:wall_banner":
        name = f"minecraft:{banner_color}_wall_banner"
        fd = int(states.get("facing_direction", 2))
        props["facing"] = FACING_6.get(fd, "north")
        if props["facing"] in ("up", "down"):
            props["facing"] = "north"
        return name, props

    # Double slabs
    is_double_slab = False
    if name.endswith("_double_slab"):
        name = name[:-len("_double_slab")] + "_slab"
        is_double_slab = True

    # Direct renames
    if name in DIRECT_RENAMES:
        orig = name
        name = DIRECT_RENAMES[name]
        # Autumn poplar leaves -> turned maple/ginkgo leaves
        if orig in ("minecraft:red_poplar_leaves", "minecraft:yellow_poplar_leaves", "minecraft:orange_poplar_leaves"):
            props["turned"] = "true"
            props["persistent"] = _bool_str(persistent_leaves)
            return name, props

    # Torches: Bedrock uses minecraft:torch with torch_facing_direction
    if name == "minecraft:torch":
        tfd = states.get("torch_facing_direction", "top")
        if isinstance(tfd, str) and tfd in ("north", "south", "east", "west"):
            # Bedrock's torch_facing_direction is the side the torch is attached TO, opposite of Java wall_torch facing
            opp = {"north": "south", "south": "north", "east": "west", "west": "east"}
            return "minecraft:wall_torch", {"facing": opp[tfd]}
        return "minecraft:torch", {}

    # Pillars / logs / wood / hay / chain
    if "pillar_axis" in states:
        props["axis"] = str(states["pillar_axis"])
    elif "knights:axis" in states:
        props["axis"] = str(states["knights:axis"])

    # Slabs
    if name.endswith("_slab"):
        if is_double_slab:
            props["type"] = "double"
        else:
            vh = states.get("minecraft:vertical_half", "bottom")
            props["type"] = "top" if vh == "top" else "bottom"
        return name, props

    # Stairs
    if name.endswith("_stairs"):
        wd = int(states.get("weirdo_direction", 0))
        props["facing"] = STAIR_DIRS.get(wd, "north")
        props["half"] = "top" if states.get("upside_down_bit", 0) else "bottom"
        return name, props

    # Doors (custom fir_door or vanilla doors)
    if name.endswith("_door"):
        if bedrock_name == "knights:fir_door_top":
            props["half"] = "upper"
        elif bedrock_name == "knights:fir_door_bottom":
            props["half"] = "lower"
        elif "minecraft:multi_block_part" in states:
            props["half"] = "upper" if int(states["minecraft:multi_block_part"]) == 1 else "lower"
        else:
            props["half"] = "upper" if states.get("upper_block_bit", 0) else "lower"
        if "minecraft:cardinal_direction" in states:
            props["facing"] = str(states["minecraft:cardinal_direction"])
        elif "direction" in states:
            props["facing"] = DOOR_DIRS.get(int(states["direction"]), "north")
        else:
            props["facing"] = "north"
        props["open"] = _bool_str(states.get("open_bit", states.get("knights:open", states.get("knights:is_open", 0))))
        props["hinge"] = "right" if states.get("door_hinge_bit", states.get("knights:hinge_right", 0)) else "left"
        return name, props

    # Trapdoors
    if name.endswith("_trapdoor"):
        d = int(states.get("direction", 0))
        props["facing"] = TRAPDOOR_DIRS.get(d, "north")
        props["half"] = "top" if states.get("upside_down_bit", 0) else "bottom"
        props["open"] = _bool_str(states.get("open_bit", 0))
        return name, props

    # Fence gates
    if name.endswith("_fence_gate"):
        if "minecraft:cardinal_direction" in states:
            props["facing"] = str(states["minecraft:cardinal_direction"])
        elif "direction" in states:
            props["facing"] = CARDINAL_2.get(int(states["direction"]), "north")
        props["open"] = _bool_str(states.get("open_bit", 0))
        return name, props

    # Lanterns
    if name in ("minecraft:lantern", "minecraft:soul_lantern"):
        props["hanging"] = _bool_str(states.get("hanging", 0))
        return name, props

    # Leaves
    if name.endswith("_leaves"):
        props["persistent"] = _bool_str(persistent_leaves)
        return name, props

    # Dark bamboo
    if name == "jaymoskingdoms:dark_bamboo":
        lv = str(states.get("knights:dark_bamboo_leaves", "none"))
        if lv not in ("none", "small", "large"):
            lv = "none"
        props["leaves"] = lv
        return name, props

    # Tall double plants
    if name in ("jaymoskingdoms:tall_pampas_grass", "minecraft:tall_grass", "minecraft:large_fern"):
        if "knights:half" in states:
            props["half"] = "upper" if states["knights:half"] == "upper" else "lower"
        else:
            props["half"] = "upper" if states.get("upper_block_bit", 0) else "lower"
        return name, props

    # Beds
    if name.endswith("_bed"):
        props["facing"] = CARDINAL_2.get(int(states.get("direction", 0)), "north")
        props["part"] = "head" if states.get("head_piece_bit", 0) else "foot"
        return name, props

    # Directional blocks (chests, barrels, furnaces, ladders, wall signs, bells, lecterns, campfires, etc.)
    if "minecraft:cardinal_direction" in states:
        props["facing"] = str(states["minecraft:cardinal_direction"])
    elif "minecraft:facing_direction" in states:
        f = str(states["minecraft:facing_direction"])
        if f in ("north", "south", "east", "west", "up", "down"):
            props["facing"] = f
    elif "facing_direction" in states:
        f = FACING_6.get(int(states["facing_direction"]), "north")
        if name in ("minecraft:barrel", "minecraft:dispenser", "minecraft:dropper", "minecraft:observer", "minecraft:piston"):
            props["facing"] = f
        elif f not in ("up", "down"):
            props["facing"] = f

    # Vines
    if name == "minecraft:vine" and "vine_direction_bits" in states:
        bits = int(states["vine_direction_bits"])
        props["south"] = _bool_str(bits & 1)
        props["west"] = _bool_str(bits & 2)
        props["north"] = _bool_str(bits & 4)
        props["east"] = _bool_str(bits & 8)

    # Candles
    if name.endswith("candle"):
        props["candles"] = str(min(4, max(1, int(states.get("candles", 0)) + 1)))
        props["lit"] = _bool_str(states.get("lit", 0))

    return name, props


def convert_bytes(mcstructure_bytes: bytes, keep_air: bool = False, banner_color: str = "red",
                  persistent_leaves: bool = True, keep_jigsaw: bool = False) -> bytes:
    nbt = read_le_nbt(mcstructure_bytes)
    sx, sy, sz = nbt["size"]
    indices = nbt["structure"]["block_indices"][0]
    bedrock_pal = nbt["structure"]["palette"]["default"]["block_palette"]

    java_palette = []
    pal_index = {}

    def get_pal_idx(name: str, props: dict) -> int:
        key = (name, tuple(sorted(props.items())))
        if key not in pal_index:
            pal_index[key] = len(java_palette)
            entry = {"Name": (TAG_STRING, name)}
            if props:
                entry["Properties"] = (TAG_COMPOUND, {k: (TAG_STRING, v) for k, v in sorted(props.items())})
            java_palette.append(entry)
        return pal_index[key]

    blocks = []
    # Bedrock index order is x * (sy * sz) + y * sz + z
    i = 0
    for x in range(sx):
        for y in range(sy):
            for z in range(sz):
                bidx = indices[i]
                i += 1
                if bidx < 0 or bidx >= len(bedrock_pal):
                    continue
                b = bedrock_pal[bidx]
                bname = b["name"]
                if bname == "minecraft:air" and not keep_air:
                    continue
                translated = translate_block(bname, b.get("states", {}), banner_color=banner_color,
                                             persistent_leaves=persistent_leaves, keep_jigsaw=keep_jigsaw)
                if translated is None:
                    continue
                jname, jprops = translated
                pidx = get_pal_idx(jname, jprops)
                blocks.append({
                    "pos": (TAG_LIST, (TAG_INT, [x, y, z])),
                    "state": (TAG_INT, pidx),
                })

    root = {
        "DataVersion": (TAG_INT, DATA_VERSION),
        "size": (TAG_LIST, (TAG_INT, [sx, sy, sz])),
        "palette": (TAG_LIST, (TAG_COMPOUND, java_palette)),
        "blocks": (TAG_LIST, (TAG_COMPOUND, blocks)),
        "entities": (TAG_LIST, (TAG_COMPOUND, [])),
    }
    return write_java_nbt(root)


def main():
    ap = argparse.ArgumentParser(description="Convert Bedrock .mcstructure to Java .nbt")
    ap.add_argument("input", nargs="?", help="Input .mcstructure file (omit if using --zip)")
    ap.add_argument("output", help="Output .nbt file")
    ap.add_argument("--zip", dest="zip_path", help="Read entry directly from .mcaddon zip")
    ap.add_argument("--entry", help="Entry path inside --zip")
    ap.add_argument("--keep-air", action="store_true", help="Keep air blocks in template")
    ap.add_argument("--banner-color", default="red", help="Java dye color for standing/wall banners")
    ap.add_argument("--natural-leaves", action="store_true", help="Set persistent=false on leaves")
    ap.add_argument("--keep-jigsaw", action="store_true", help="Keep jigsaw blocks")
    args = ap.parse_args()

    if args.zip_path:
        with zipfile.ZipFile(args.zip_path) as z:
            raw = z.read(args.entry)
    else:
        with open(args.input, "rb") as f:
            raw = f.read()

    out = convert_bytes(raw, keep_air=args.keep_air, banner_color=args.banner_color,
                        persistent_leaves=not args.natural_leaves, keep_jigsaw=args.keep_jigsaw)
    os.makedirs(os.path.dirname(os.path.abspath(args.output)), exist_ok=True)
    with open(args.output, "wb") as f:
        f.write(out)


if __name__ == "__main__":
    main()
