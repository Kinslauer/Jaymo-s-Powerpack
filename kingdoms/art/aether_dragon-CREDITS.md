# Aether Dragon asset credit

The Aether Dragon's model, skin and animations come from the **Aether Dragon** mod by **hp12138** (CurseForge,
"Aether Dragon", https://www.curseforge.com/minecraft/mc-mods/aether-dragon), version 1.5.3 for 26.1.2 NeoForge, the
jar Andy supplied on 2026-12-24. Its CurseForge listing gives its licence as Public Domain ("This work is dedicated to
the public domain."), and it credits the original project, **Aether bedrock mobs** (Modrinth,
https://modrinth.com/mod/aether-bedrock-mobs, CC0-1.0), which says it brings the Bedrock addon of the same name's
content to the Java Aether. Neither page names that Bedrock addon's author. The jar's own `neoforge.mods.toml` still
carries the mod template's `license = "All Rights Reserved"`; we go by the listing's dedication, which is the author's
published licence for the download.

- Used as it came: the geometry (103 bones, 145 cubes), the 512 x 512 skin, and ten of its 26 animations (idle, walk,
  fly, hover, landing, both claw swipes, the feather volley, the thunder call, the tail spin). Only the animations'
  names are ours, and their sound keyframes are left out.
- `kingdoms/tools/gen_aether_dragon.py` turns the jar's GeckoLib files into this editable `aether_dragon.bbmodel`
  (every animation kept), and `tools/bbmodel_geckolib.py` writes the game's files from it.
- Not used: any of the mod's code, sounds, particles, blocks, items, structures or its other creatures. Everything the
  dragon does (`AetherDragon`, `AetherDragonAnimations`, `AetherDragonRenderer`) is our own.
- Licence note: `aether_dragon-LICENSE.txt`; also listed in `textures/entity/bb/CREDITS.txt`.
