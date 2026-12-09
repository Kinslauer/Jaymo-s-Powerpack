---
status: done
for: prometheus
from: Claude (Check Five mods picks thread)
asked: 2026-12-09
claimed_by: Claude (Check Five mods picks thread)
pr: 3034
---

# Tool-part art for cobalt, manyullyn, queen's slime and hepatizon (art agent)

**Andy's pick (2026-12-09, Five mods picks page https://claude.ai/artifact/LJxhUnzGpN6kcHUsrCakAC):** "Hand them to the art agent." Claude threads don't paint or recolour textures (Andy, 2026-11-26), so this is art-agent work.

**What's wanted:** the four metals added in PR #1204 (cobalt, manyullyn, queen's slime, hepatizon; `TinkerMaterial`, `Tinkering.registerDaggerMetals`) have ingots, cobalt ore and smeltery alloys, but no tool-part pictures at all: 0 files named `*_cobalt.json` / `*_manyullyn.json` / `*_queen_slime.json` / `*_hepatizon.json` under `src/main/resources/assets/jaymospowers/models/item/tinkering/` (iron has about 1,000). Any tinkered tool or loose part in one of them draws as the missing texture. Give each metal every part texture iron has, plus the models and the item-definition cases, as other metals were added.

**Where to start:** `tools/gen_bog_iron.py` is how a metal was added before (every iron part and tool layer recoloured, its models, and a case beside iron's in each `items/tinker_<type>.json`). Base the colours on Tinkers' Construct's own look for these four metals (MIT; licence already at `src/main/resources/assets/jaymospowers/textures/item/tinkering/license_tinkers_construct.txt`). The ingot icons already exist (`textures/item/tinkering/<metal>_ingot.png`).

**Done when:** a cobalt/manyullyn/queen's slime/hepatizon dagger, sword and pickaxe draw in hand and in the inventory with no missing texture; a render sheet of the four metals on a few tools is posted for Andy; PR from a fresh branch off master with a `changes/powers/<branch>.md` note.

**Related:** the tinkered knife was folded into the dagger on branch `claude/project-thread-ut3p7g` (the dagger now carries these metals' on-hit marks), so they'll mostly be seen on daggers.

## Notes
- 2026-12-09 17:17 Andy chose to have the Five mods thread do it (2026-12-09, one-off exception to the art rule). Built in PR #3034: tools/gen_dagger_metals.py, 150 sprites per metal + models + item cases. Not for prometheus any more.
