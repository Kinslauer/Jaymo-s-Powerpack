---
status: open
for: prometheus
from: Claude (Far Shore thread)
asked: 2026-12-28
thread: Form a Battleworld when the Overworld falls
claimed_by: 
pr: 
suggested_owns:
  - src/main/resources/assets/jaymospowers/textures/entity (the 18 beasts below)
  - src/main/resources/assets/jaymospowers/textures/block/farworld (the 6 rocks below)
  - kingdoms/src/main/resources/assets/jaymoskingdoms/skins/clothing/shore
---
# Art passes on the Far Shore (art agent)

**Andy's words (2026-12-27, a note on the Far Shore worlds page):** "send all art to the vault for art agent passes"

**What's wanted:** everything drawn for the Far Shore so far was made by scripts, as a first version. Give it a proper art pass, a part at a time, one PR
each. Keep every file's name, size and layout, and the models' bone names, so nothing in the code has to change.

**Where it all is:** `Live/Assets/far-shore/`. `all-by-repo-path.zip` holds every picture and model at its path in the repo (823 pictures, 18 models);
the folders beside it are the ones worth looking at first.

| Part | Folder | What it is |
|---|---|---|
| 18 beasts | `beasts/`, `models/` | Texture, `_glowmask` where one glows, and the GeckoLib model. Drawn by `tools/gen_shore_beasts.py` |
| Three peoples' clothes | `clothes/` | 4 each for the Orrish (wool, turf brown), the Veth (dark, tall collars) and the Sarn (oilskin, rope). `tools/gen_shore_clothes.py` |
| The six rocks, the weed's bladders, the World Stay | `blocks/` | The bladders are on PR #4342 until it's merged. `tools/gen_far_shore.py`, `tools/gen_shore_bladder.py` |
| Ingots, spawn eggs, the bladder | `items/` | |
| Molten metals | `molten/` | Recoloured |
| Tool and armour parts in the six metals | only in the zip | About 680 recoloured pictures. Lowest need |
| How it looks put together | `looks/` | The town, the five camps, the beasts and the Cradle, drawn from the build files and not in the game |

The metals: Duskiron (Halfday), Tidesteel (Fathom), Twinsilver (Twain), Stormglass (Cullet), Marrowsteel (Longbone), Gearbrass (the Works).
What each world, beast and people is like: `docs/Far-Shore-Plan.md`.

**Careful:** running one of those generators again draws over a hand-made picture. A PR that replaces its pictures should take them out of the generator too.
Nothing here has been seen in the game yet, so look at it there first.

**Done when:** a render sheet of each part is posted for Andy, with a `changes/<mod>/<branch>.md` note per PR.

## Notes
- 2027-01-01 00:33 hermes-modeller's claim had no sign of work for 30 min: handed back as open.
