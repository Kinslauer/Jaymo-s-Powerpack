"""Ports four cars of the Cars mod (Pokato, MIT: code and art) into Jaymo's Powers as the future's cars.

Andy's Patch 8: exactly four cars, found only in the future's ruins. The Cars mod keeps each body as a binary mesh
("CSMH": a list of named groups of quads, 4 vertices of x, y, z, u, v, nx, ny, nz each, positions in sixteenths of a block,
y down) and builds the rest (wheels, doors that swing, lights) in code. We keep the body meshes and the paint, and flatten
each mesh to one list of quads in blocks, y up, nose to +z, ready to draw with one render call:
  * each group is written in its own frame (see port()), so the nose, tail, sides, doors and cab top are moved to where
    the car has them, doors closed;
  * the glass and the exhaust tips are left out, and the whole body is lifted to sit {@link RIDE} blocks above the ground;
  * the wheels are not in the mesh: the game draws its own (FutureCarRenderer) at the axles, radius and track this
    writes to the .json, read off the wheel arches.
Our names: hatchback = runabout, pickup = hauler, muscle = bruiser, roadster = dasher.

Usage (from the repository root), with the Cars 1.16.2 Fabric jar unpacked in <cars>:
    python3 -I tools/car_port.py <cars-unpacked-folder>

Writes src/main/resources/assets/jaymospowers/car_meshes/<name>.quads and <name>.json (size, axles, wheels), and copies the paint to
textures/entity/future/car_<name>.png when it isn't there yet (so our repaints stay).
"""
import json
import shutil
import struct
import sys
from pathlib import Path

CARS = {"hatchback": "runabout", "pickup": "hauler", "muscle": "bruiser", "roadster": "dasher"}
# how far above the ground the body's lowest point rides (blocks); the wheels' radius is 0.34
RIDE = 0.22
DOOR_GROUPS = ("/d_door_r", "/d_door_l")


def load(path: Path):
    data = path.read_bytes()
    magic, version, count = struct.unpack_from(">iii", data, 0)
    assert magic == 0x43534D48 and version == 1, path
    o = 12
    entries = []
    for _ in range(count):
        (n,) = struct.unpack_from(">H", data, o)
        o += 2
        name = data[o:o + n].decode()
        o += n
        (quads,) = struct.unpack_from(">i", data, o)
        o += 4
        floats = struct.unpack_from(">%df" % (quads * 32), data, o)
        o += quads * 128
        entries.append((name, quads, list(floats)))
    assert o == len(data), path
    return entries


def bounds(entries, axis):
    values = [f[i] for _, _, f in entries for i in range(axis, len(f), 8)]
    return min(values), max(values)


def classify(name: str) -> str:
    if any(g in name for g in DOOR_GROUPS):
        return "doorR" if "_door_r" in name else "doorL"
    for tag in ("zR", "zl", "zf", "zr"):
        if "_" + tag in name.split("/d_")[0].rsplit("/", 1)[-1] or name.endswith("_" + tag):
            return "zone" + tag[1]
    return "top"


def shift(entries, dx, dy, dz):
    for _, _, f in entries:
        for i in range(0, len(f), 8):
            f[i] += dx
            f[i + 1] += dy
            f[i + 2] += dz


def port(src: Path, ours: str, out: Path, cars: Path) -> None:
    """The mesh's groups are each written in their own frame: the nose (zf) and tail (zr) start at their own z = 0, each
    side (zR, zl) at its own x = 0, the doors at their hinges, and the cab top (roof, pillars' header, windscreen) one
    belt-line higher than the body. The Cars mod puts them together in code; we put them together here, closed."""
    entries = [e for e in load(src) if "/g_" not in e[0] and not e[0].startswith("g_")]
    # the glass is left out: these cars are a lifetime past the end and their windows are gone
    groups = {"top": [], "zoneR": [], "zonel": [], "zonef": [], "zoner": [], "doorR": [], "doorL": []}
    for e in entries:
        groups[classify(e[0])].append(e)
    side = [e for e in groups["zoneR"] if e[0].startswith("b_body")]
    door_len = max(bounds(groups["doorR"], 2)[1] - bounds(groups["doorR"], 2)[0], 0.0)
    # the door opening: the side piece as long as the door
    opening = min(side, key=lambda e: abs((bounds([e], 2)[1] - bounds([e], 2)[0]) - door_len))
    o_x = bounds([opening], 0)[1]
    o_zhi = bounds([opening], 2)[1]
    belt = bounds([opening], 1)[0]
    s_zlo, s_zhi = bounds(side, 2)
    outer = bounds([e for e in groups["zonef"] if e[0].startswith("b_body")], 0)[1]
    side_x = outer - bounds(side, 0)[1]
    # the exhaust tips (the tail's trim reaching past its body): rusted off, they'd only hang loose under a car with no floor
    tail = bounds([e for e in groups["zoner"] if e[0].startswith("b_body")], 2)[0]
    groups["zoner"] = [e for e in groups["zoner"] if not (e[0].startswith("t_trim") and bounds([e], 2)[0] < tail - 0.5)]
    shift(groups["zonef"], 0.0, 0.0, s_zhi)
    shift(groups["zoner"], 0.0, 0.0, s_zlo)
    shift(groups["zoneR"], side_x, 0.0, 0.0)
    shift(groups["zonel"], -side_x, 0.0, 0.0)
    shift(groups["doorR"], side_x + o_x, belt, o_zhi)
    shift(groups["doorL"], -(side_x + o_x), belt, o_zhi)
    shift(groups["top"], 0.0, -belt, 0.0)
    everything = [e for g in groups.values() for e in g]
    y_low = max(f[i + 1] for _, _, f in everything for i in range(0, len(f), 8))  # y is down: the largest is the lowest point
    x_lo, x_hi = bounds(everything, 0)
    z_lo, z_hi = bounds(everything, 2)
    y_top = min(f[i + 1] for _, _, f in everything for i in range(0, len(f), 8))
    quads = []
    for _, n, f in everything:
        for q in range(n):
            quad = []
            for v in range(4):
                x, y, z, u, w, nx, ny, nz = f[(q * 4 + v) * 8:(q * 4 + v) * 8 + 8]
                # sixteenths, y down -> blocks, y up, turned about the vertical so the nose points to +z
                quad.append((-x / 16.0, (y_low - y) / 16.0 + RIDE, z / 16.0, u, w, -nx, -ny, nz))
            quads.append(quad)
    (out / "car_meshes").mkdir(parents=True, exist_ok=True)
    with open(out / "car_meshes" / f"{ours}.quads", "wb") as fh:
        fh.write(struct.pack(">i", len(quads)))
        for quad in quads:
            for vertex in quad:
                fh.write(struct.pack(">8f", *vertex))
    # the wheel arches: the arch trim's centre in the nose and in the tail
    def arches(zone):
        return [e for e in groups[zone] if e[0].startswith("t_trim") and bounds([e], 0)[1] > 0
                and abs(bounds([e], 0)[1] - bounds([e], 0)[0]) < 0.05]

    def arch(zone):
        zl, zh = bounds(arches(zone), 2)
        return (zl + zh) / 32.0

    # the wheels fill the arches: as wide as the arch is long, up to just under its top; centred between the arch's
    # inner wall and the body's side
    both = arches("zonef") + arches("zoner")
    arch_half = min((bounds([e], 2)[1] - bounds([e], 2)[0]) / 2.0 for e in both) / 16.0
    arch_top = (y_low - bounds(both, 1)[0]) / 16.0 + RIDE
    wheel = min(arch_half - 0.04, (arch_top - 0.06) / 2.0)
    track = (bounds(both, 0)[1] + outer) / 32.0
    meta = {"halfWidth": round((x_hi - x_lo) / 32.0, 3), "front": round(z_hi / 16.0, 3), "rear": round(z_lo / 16.0, 3),
            "height": round((y_low - y_top) / 16.0 + RIDE, 3), "length": round((z_hi - z_lo) / 16.0, 3),
            "frontAxle": round(arch("zonef"), 3), "rearAxle": round(arch("zoner"), 3),
            "wheel": round(wheel, 3), "track": round(track, 3), "quads": len(quads)}
    (out / "car_meshes" / f"{ours}.json").write_text(json.dumps(meta, indent=1))
    tex = out / "textures/entity/future"
    tex.mkdir(parents=True, exist_ok=True)
    if not (tex / f"car_{ours}.png").exists():
        shutil.copyfile(cars / f"assets/cars/textures/entity/{src.stem}.png", tex / f"car_{ours}.png")
    print(ours, meta)


def main() -> None:
    cars = Path(sys.argv[1])
    out = Path("src/main/resources/assets/jaymospowers")
    for src, ours in CARS.items():
        port(cars / f"assets/cars/meshes/{src}.bin", ours, out, cars)


if __name__ == "__main__":
    main()
