# Luki's Grand Capitals pack port

Original: lukidonu, Luki's Grand Capitals 1.1.3, supplied by Andy with permission to port. Original All Rights Reserved licence remains; no broader redistribution permission is implied.

Rebuild: install nbtlib, then run `python ports/lukis-grand-capitals/build_port.py`. Copy the output into dist after validation. Upstream jar is retained for reproducibility.

The port targets Minecraft 26.3 data format 121.0. Legacy duplicate directories and other-loader metadata are omitted. Seven structures use private IDs, preventing replacement of vanilla or other mods' villages, outposts and huts. Village placement retains the original spacing and separation. Outposts and huts use separate salts at the same spacing. The village tag is additive; Kingdoms treats these as ordinary settlements, preserving the Epic-only kingdom rule. Original vanilla loot overrides are private tables referenced from the port's NBT chests. Worldgen heightmap uses WORLD_SURFACE_WG as in the installed target game's data.

Validation: Gradle build passed in the working checkout; built the jar and checked custom JSON pool/template links. No client or server was launched. Runtime registry loading, NBT data fixing, terrain placement, nearby structure overlaps, and actual Kingdoms settlement behaviour still need in-game verification. Existing chunks are unchanged.

The original outpost points connector references an absent pool. An empty fallback pool now terminates it. The build also validates custom jigsaw and loot references in all NBT templates.
