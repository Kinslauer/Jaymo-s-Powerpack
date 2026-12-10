"""Recovers a Mythos & Mortals creature's model and keyframed animations from the mod's jar, as Java for Kingdoms.

Mythos & Mortals (Darkblade, MIT; see licenses/mythos-and-mortals) builds its creatures in code: a model class with a
createBodyLayer() (vanilla's MeshDefinition / CubeListBuilder / PartPose builders) and an animation class of vanilla
AnimationDefinitions (Blockbench's "Animation Java" export). There is no .bbmodel or GeckoLib file to copy, so this
tool reads the two classes' bytecode with `javap` and replays the builder calls the way a decompiler would. Every
number is the original's; nothing is retyped. The jar is never run.

It writes, for Kingdoms' keyframed creatures (the RigModel / CreatureAnim pattern of the glowwood creatures):

    kingdoms/src/client/java/com/jaymoskingdoms/client/mythos/geo/<Name>Geometry.java     the parts under a "root"
    kingdoms/src/client/java/com/jaymoskingdoms/client/mythos/anim/<Name>Animations.java  one constant per animation

and copies the creature's textures and sounds into Kingdoms' assets (the ones named on the command line).

The jar is Forge 1.20.1, so its calls are SRG names (m_171599_ ...). The few the model and animation classes use are
mapped below; each was checked against Forge's MCPConfig 1.20.1 joined.tsrg and Mojang's 1.20.1 client mappings
(2026-12-09). An unknown call stops the tool rather than guess.

Run from the project root (needs `javap` from any JDK):
    python3 -I tools/recover_mythos_models.py <path to>/mythosmortals-1.0.4-1.20.1.jar harpy
The names it knows are in CREATURES.
"""
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CLIENT = ROOT / "kingdoms" / "src" / "client" / "java" / "com" / "jaymoskingdoms" / "client" / "mythos"
ASSETS = ROOT / "kingdoms" / "src" / "main" / "resources" / "assets" / "jaymoskingdoms"
MYTHOS = "net/darkblade/mythosmortals/entity/"

# name -> (our class prefix, model class, layer method, animation class or None, {jar texture: our texture},
#          {jar sound folder: our sound folder}, what it is)
CREATURES = {
    "harpy": ("PeakHarpy", MYTHOS + "arpy/client/render/ArpyModel", "createBodyLayer", MYTHOS + "arpy/client/render/ArpyAnimation",
              {"arpy.png": "peak_harpy.png", "arpy_armored.png": "peak_harpy_armoured.png"}, {"arpy": "peak_harpy"},
              "the peak harpy"),
    "owl": ("BronzeOwl", MYTHOS + "owl/client/render/CopperOwlModel", "createBodyLayer", MYTHOS + "owl/client/render/OwlAnimation",
            {"copper_owl.png": "bronze_owl.png"}, {"owl": "bronze_owl"},
            "the bronze owl"),
    "pegasus": ("Pegasus", MYTHOS + "pegasus/client/render/PegasusModel", "createBodyLayer", MYTHOS + "pegasus/client/render/PegasusAnimation",
                {"pegasus/pegasus.png": "pegasus.png", "pegasus/saddle_layer.png": "pegasus_saddle.png",
                 "pegasus/bridle_layer.png": "pegasus_bridle.png", "pegasus/iron_armor_layer.png": "pegasus_armour_iron.png",
                 "pegasus/gold_armor_layer.png": "pegasus_armour_gold.png", "pegasus/diamond_armor_layer.png": "pegasus_armour_diamond.png",
                 "pegasus/netherite_armor_layer.png": "pegasus_armour_netherite.png"}, {"pegasus": "pegasus"},
                "the pegasus"),
    "minotaur": ("HallMinotaur", MYTHOS + "minotaur/client/render/MinotaurModel", "createBodyLayer",
                 MYTHOS + "minotaur/client/render/MinotaurAnimation", {"minotaur.png": "hall_minotaur.png"},
                 {"minotaur": "minotaur"}, "the hall minotaur"),
}

# SRG name -> what it is, checked against MCPConfig 1.20.1 + Mojang's mappings
SRG = {
    "m_171576_": "MeshDefinition.getRoot", "m_171599_": "PartDefinition.addOrReplaceChild",
    "m_171558_": "CubeListBuilder.create", "m_171514_": "CubeListBuilder.texOffs",
    "m_171480_": "CubeListBuilder.mirror", "m_171555_": "CubeListBuilder.mirror",
    "m_171488_": "CubeListBuilder.addBox", "m_171419_": "PartPose.offset", "m_171423_": "PartPose.offsetAndRotation",
    "m_171565_": "LayerDefinition.create",
    "m_232275_": "AnimationDefinition.Builder.withLength", "m_232274_": "AnimationDefinition.Builder.looping",
    "m_232279_": "AnimationDefinition.Builder.addAnimation", "m_232282_": "AnimationDefinition.Builder.build",
    "m_253186_": "KeyframeAnimations.degreeVec", "m_253126_": "KeyframeAnimations.posVec",
    "m_253004_": "KeyframeAnimations.scaleVec",
}
FIELDS = {
    "f_232250_": "AnimationChannel.Targets.POSITION", "f_232251_": "AnimationChannel.Targets.ROTATION",
    "f_232252_": "AnimationChannel.Targets.SCALE",
    "f_232229_": "AnimationChannel.Interpolations.LINEAR", "f_232230_": "AnimationChannel.Interpolations.CATMULLROM",
}


def javap(jar, entry, workdir):
    with zipfile.ZipFile(jar) as z:
        z.extract(entry + ".class", workdir)
    out = subprocess.run(["javap", "-p", "-c", "-constants", str(Path(workdir) / (entry + ".class"))],
                         check=True, capture_output=True, text=True).stdout
    return out.split("\n")


def method(lines, signature):
    start = next(i for i, line in enumerate(lines) if signature in line)
    end = start + 1
    while end < len(lines) and not re.match(r"  (public|static|private|protected)", lines[end]):
        end += 1
    return lines[start:end]


def constant(rest):
    kind, value = re.search(r"// (float|String|int|double|long) (.*)", rest).groups()
    if kind == "float":
        return float(value.rstrip("f"))
    if kind in ("int", "long"):
        return int(value.rstrip("l"))
    if kind == "double":
        return float(value.rstrip("d"))
    return value


def replay(code):
    """Runs the bytecode of one method on a symbolic stack. Calls come back as (what, args, receiver) through on_call."""
    stack, local = [], {}
    for line in code:
        m = re.match(r"\s+\d+: (\w+)\s*(.*)", line)
        if not m:
            continue
        op, rest = m.groups()
        if op in ("ldc", "ldc_w", "ldc2_w"):
            stack.append(constant(rest))
        elif op.startswith("fconst_") or op.startswith("dconst_"):
            stack.append(float(op[-1]))
        elif op.startswith("iconst_"):
            stack.append(-1 if op == "iconst_m1" else int(op[-1]))
        elif op in ("bipush", "sipush"):
            stack.append(int(rest))
        elif op == "new":
            stack.append({"new": re.search(r"// class (\S+)", rest).group(1)})
        elif op == "getstatic":
            field = re.search(r"\.(f_\d+_)", rest)
            if not field or field.group(1) not in FIELDS:
                raise SystemExit("unknown field: " + rest)
            stack.append(("field", FIELDS[field.group(1)]))
        elif op == "putstatic":
            yield ("putstatic", re.search(r"// Field (\w+)", rest).group(1), stack.pop())
        elif op == "dup":
            stack.append(stack[-1])
        elif op == "pop":
            stack.pop()
        elif op.startswith("astore"):
            local[int(rest) if op == "astore" else int(op[-1])] = stack.pop()
        elif op.startswith("aload"):
            stack.append(local[int(rest) if op == "aload" else int(op[-1])])
        elif op == "anewarray":
            stack[-1] = [None] * stack[-1]
        elif op == "aastore":
            value, index, array = stack.pop(), stack.pop(), stack.pop()
            array[index] = value
        elif op.startswith("invoke"):
            target = re.search(r"// (?:Interface)?Method (\S+)", rest).group(1)
            name, descriptor = target.split(":", 1)
            arguments = re.match(r"\((.*?)\)", descriptor).group(1)
            count = len(re.findall(r"\[*(?:[FZIJD]|L[^;]*;)", arguments))
            args = [stack.pop() for _ in range(count)][::-1]
            if name.endswith('"<init>"'):
                obj = stack.pop()
                if isinstance(obj, dict):
                    obj["args"] = args
                continue
            receiver = stack.pop() if op != "invokestatic" else None
            srg = re.search(r"(m_\d+_)", name)
            what = SRG.get(srg.group(1)) if srg else None
            if what is None:
                raise SystemExit("unknown call: " + target)
            result = yield ("call", what, args, receiver, arguments)
            if not descriptor.endswith(")V"):
                stack.append(result)
        elif op in ("return", "areturn"):
            return
        else:
            raise SystemExit("unhandled op: " + op + " " + rest)


def geometry(lines, layer_method):
    """The parts (name, parent, pose, cubes) and the texture size of the model's layer method."""
    parts, size = [], None
    gen = replay(method(lines, "LayerDefinition " + layer_method + "()"))
    result = None
    try:
        event = gen.send(None)
        while True:
            kind, what, args, receiver, _ = event
            if what == "MeshDefinition.getRoot":
                result = {"name": "root"}
            elif what == "CubeListBuilder.create":
                result = {"cubes": [], "uv": (0, 0), "mirror": False}
            elif what == "CubeListBuilder.texOffs":
                receiver["uv"] = tuple(args)
                result = receiver
            elif what == "CubeListBuilder.mirror":
                receiver["mirror"] = bool(args[0]) if args else True
                result = receiver
            elif what == "CubeListBuilder.addBox":
                grow = args[6]["args"][0] if len(args) > 6 and isinstance(args[6], dict) else 0.0
                receiver["cubes"].append({"uv": receiver["uv"], "mirror": receiver["mirror"], "box": args[:6], "grow": grow})
                result = receiver
            elif what == "PartPose.offset":
                result = ("pose", list(args), [0.0, 0.0, 0.0])
            elif what == "PartPose.offsetAndRotation":
                result = ("pose", list(args[:3]), list(args[3:]))
            elif what == "PartDefinition.addOrReplaceChild":
                part = {"name": args[0], "parent": receiver["name"], "pos": args[2][1], "rot": args[2][2], "cubes": args[1]["cubes"]}
                parts.append(part)
                result = part
            elif what == "LayerDefinition.create":
                size = (args[1], args[2])
                result = None
            else:
                raise SystemExit("not a model call: " + what)
            event = gen.send(result)
    except StopIteration:
        pass
    names = [p["name"] for p in parts]
    if len(set(names)) != len(names):
        raise SystemExit("two parts share a name; the animations would not know which")
    return parts, size


def animations(lines):
    """Each AnimationDefinition constant: its length, looping, and channels (bone, target, keyframes)."""
    found = {}
    gen = replay(method(lines, "static {}"))
    result = None
    try:
        event = gen.send(None)
        while True:
            if event[0] == "putstatic":
                found[event[1]] = event[2]
                result = None
            else:
                _, what, args, receiver, _ = event
                if what == "AnimationDefinition.Builder.withLength":
                    result = {"length": args[0], "looping": False, "channels": []}
                elif what == "AnimationDefinition.Builder.looping":
                    receiver["looping"] = True
                    result = receiver
                elif what == "AnimationDefinition.Builder.addAnimation":
                    channel = args[1]["args"]
                    frames = [(k["args"][0], k["args"][1], k["args"][2][1]) for k in channel[1]]
                    receiver["channels"].append((args[0], channel[0][1], frames))
                    result = receiver
                elif what == "AnimationDefinition.Builder.build":
                    result = receiver
                elif what in ("KeyframeAnimations.degreeVec", "KeyframeAnimations.posVec", "KeyframeAnimations.scaleVec"):
                    result = (what.split(".")[1], list(args))
                else:
                    raise SystemExit("not an animation call: " + what)
            event = gen.send(result)
    except StopIteration:
        pass
    return found


def f(x):
    return "%.4fF" % x


def constant_name(field):
    return re.sub(r"[^A-Z0-9]+", "_", field.upper()).strip("_")


def write_geometry(prefix, what, parts, size, jar_class):
    out = [
        "// GENERATED by tools/recover_mythos_models.py from Mythos & Mortals' " + jar_class.split("/")[-1] + " (MIT, see licenses/mythos-and-mortals).",
        "// Do not edit; run the tool again.",
        "package com.jaymoskingdoms.client.mythos.geo;",
        "",
        "import net.minecraft.client.model.geom.PartPose;",
        "import net.minecraft.client.model.geom.builders.CubeDeformation;",
        "import net.minecraft.client.model.geom.builders.CubeListBuilder;",
        "import net.minecraft.client.model.geom.builders.LayerDefinition;",
        "import net.minecraft.client.model.geom.builders.MeshDefinition;",
        "import net.minecraft.client.model.geom.builders.PartDefinition;",
        "",
        "/** Geometry of " + what + ": its parts, cubes and UVs, under one \"root\" part. */",
        "public final class " + prefix + "Geometry {",
        "\tpublic static final int TEXTURE_WIDTH = %d;" % size[0],
        "\tpublic static final int TEXTURE_HEIGHT = %d;" % size[1],
        "",
        "\tprivate " + prefix + "Geometry() {",
        "\t}",
        "",
        "\tpublic static LayerDefinition createBodyLayer() {",
        "\t\tMeshDefinition mesh = new MeshDefinition();",
        "\t\tPartDefinition p_root = mesh.getRoot().addOrReplaceChild(\"root\", CubeListBuilder.create(), PartPose.ZERO);",
    ]
    for p in parts:
        builder = "CubeListBuilder.create()"
        for c in p["cubes"]:
            builder += "\n\t\t\t\t.texOffs(%d, %d)" % c["uv"]
            if c["mirror"]:
                builder += ".mirror()"
            builder += ".addBox(%s, new CubeDeformation(%s))" % (", ".join(f(v) for v in c["box"]), f(c["grow"]))
            if c["mirror"]:
                builder += ".mirror(false)"
        pose = "PartPose.offsetAndRotation(%s)" % ", ".join(f(v) for v in p["pos"] + p["rot"]) if any(p["rot"]) \
            else "PartPose.offset(%s)" % ", ".join(f(v) for v in p["pos"])
        out.append("\t\tPartDefinition p_%s = p_%s.addOrReplaceChild(\"%s\", %s,\n\t\t\t\t%s);" % (p["name"], p["parent"], p["name"], builder, pose))
    out += [
        "\t\treturn LayerDefinition.create(mesh, TEXTURE_WIDTH, TEXTURE_HEIGHT);",
        "\t}",
        "}",
        "",
    ]
    path = CLIENT / "geo" / (prefix + "Geometry.java")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("\n".join(out), encoding="utf-8")
    # the generated file never uses p_<leaf> after it is made; javac only warns, which is fine
    return path


def write_animations(prefix, what, found, jar_class):
    out = [
        "// GENERATED by tools/recover_mythos_models.py from Mythos & Mortals' " + jar_class.split("/")[-1] + " (MIT, see licenses/mythos-and-mortals).",
        "// Do not edit; run the tool again.",
        "package com.jaymoskingdoms.client.mythos.anim;",
        "",
        "import net.minecraft.client.animation.AnimationChannel;",
        "import net.minecraft.client.animation.AnimationDefinition;",
        "import net.minecraft.client.animation.Keyframe;",
        "import net.minecraft.client.animation.KeyframeAnimations;",
        "",
        "/** Keyframed animations of " + what + ". */",
        "public final class " + prefix + "Animations {",
        "\tprivate " + prefix + "Animations() {",
        "\t}",
    ]
    for field, anim in found.items():
        out.append("")
        line = "\tpublic static final AnimationDefinition %s = AnimationDefinition.Builder.withLength(%s)%s" % (
            constant_name(field), f(anim["length"]), ".looping()" if anim["looping"] else "")
        out.append(line)
        for bone, target, frames in anim["channels"]:
            keys = ",\n".join("\t\t\t\t\tnew Keyframe(%s, KeyframeAnimations.%s(%s), %s)" % (f(t), vec[0], ", ".join(f(v) for v in vec[1]), interp)
                              for t, vec, interp in frames)
            out.append("\t\t\t.addAnimation(\"%s\", new AnimationChannel(%s,\n%s))" % (bone, target, keys))
        out[-1] += ""
        out.append("\t\t\t.build();")
    out += ["}", ""]
    path = CLIENT / "anim" / (prefix + "Animations.java")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("\n".join(out), encoding="utf-8")
    return path


def main(jar, name):
    prefix, model, layer, anim, textures, sounds, what = CREATURES[name]
    with tempfile.TemporaryDirectory() as work:
        model_lines = javap(jar, model, work)
        anim_lines = javap(jar, anim, work) if anim else None
    parts, size = geometry(model_lines, layer)
    print(write_geometry(prefix, what, parts, size, model), len(parts), "parts,", sum(len(p["cubes"]) for p in parts), "cubes, texture", size)
    if anim_lines:
        found = animations(anim_lines)
        bones = {p["name"] for p in parts}
        for a in found.values():
            for bone, _, _ in a["channels"]:
                if bone not in bones:
                    raise SystemExit("an animation moves a bone the model hasn't: " + bone)
        print(write_animations(prefix, what, found, anim), len(found), "animations:", ", ".join(found))
    with zipfile.ZipFile(jar) as z:
        for src, dst in textures.items():
            target = ASSETS / "textures" / "entity" / "mythos" / dst
            target.parent.mkdir(parents=True, exist_ok=True)
            with z.open("assets/mythosmortals/textures/entity/" + src) as i, open(target, "wb") as o:
                shutil.copyfileobj(i, o)
            print(target)
        for src, dst in sounds.items():
            folder = "assets/mythosmortals/sounds/entity/" + src + "/"
            for entry in z.namelist():
                if entry.startswith(folder) and entry.endswith(".ogg"):
                    target = ASSETS / "sounds" / "mythos" / dst / entry[len(folder):]
                    target.parent.mkdir(parents=True, exist_ok=True)
                    with z.open(entry) as i, open(target, "wb") as o:
                        shutil.copyfileobj(i, o)
                    print(target)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
