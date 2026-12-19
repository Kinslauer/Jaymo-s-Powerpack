"""26.3: StructureProcessor is an interface whose codec() names its MapCodec, and processor types are registered as
MapCodecs. Rewrites YUNG's processors and their modules to match (run once over the copied sources)."""
import re, sys
from pathlib import Path
WRAP = "com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegisterStructureProcessorType"
IMP_TYPE = "import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;\n"
for p in Path(sys.argv[1]).rglob("*.java"):
    t = o = p.read_text()
    # module fields
    t, n1 = re.subn(r"StructureProcessorType<(\w+)> (\w+) = \(\) -> (\w+)\.CODEC;",
                    r"AutoRegisterStructureProcessorType<\1> \2 = AutoRegisterStructureProcessorType.of(\3.CODEC);", t)
    # getType -> codec
    t, n2 = re.subn(r"(@Override\s*)?(protected|public) StructureProcessorType<\?> getType\(\)\s*\{\s*return ([\w.]+);",
                    r"@Override\n    public MapCodec<? extends StructureProcessor> codec() {\n        return \3.codec();", t)
    # class header
    t = re.sub(r"extends StructureProcessor implements ", "implements StructureProcessor, ", t)
    t = re.sub(r"extends StructureProcessor(\s*\{)", r"implements StructureProcessor\1", t)
    if t != o:
        if IMP_TYPE in t and "StructureProcessorType" not in t.replace(IMP_TYPE, ""):
            t = t.replace(IMP_TYPE, "")
        if n1 and f"import {WRAP};" not in t:
            t = re.sub(r"(package [\w.]+;\n)", r"\1\nimport " + WRAP + ";\n", t, count=1)
        if n2:
            for imp in ("com.mojang.serialization.MapCodec", "net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor"):
                if f"import {imp};" not in t:
                    t = re.sub(r"(package [\w.]+;\n)", r"\1\nimport " + imp + ";\n", t, count=1)
        p.write_text(t)
        print(p.name, n1, n2)
