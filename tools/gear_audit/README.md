# Gear audit tools

These scripts built the weapon and armour list on Andy's picks page (`docs/Gear-Audit-Plan.md`). They're kept so a
later session can rebuild the list after mods change.

Run them from the repo root, in order, each with the scratch folder as its argument (`S` below):

1. Download each gear mod's jar from the version pinned in `build.gradle` into `S/jars`, using the Modrinth maven
   (`https://api.modrinth.com/maven/maven/modrinth/<slug>/<version>/<slug>-<version>.jar`). Alex's Mobs comes from
   `cursemaven.com`. Unzip each jar's `data/`, `assets/*/lang/en_us.json` and `assets/*/items/` into `S/x/<slug>`.
2. `python3 tools/gear_audit/cand.py S`: lists every item that looks like a weapon or armour piece, by tag and by
   name (`cand.json`).
3. `python3 tools/gear_audit/routes.py S`: reads recipes (ours override the jars' recipes), the recipes `Uncraftable`
   drops, and the forging code (`WeaponParts`, `ToolBuilds`, `HeraldryForging`, `FrontierForging`,
   `KnightArmorForging`), and writes `routes.json`.
4. Filter with `noise.py` into `keep.json`, then build `extra.json` from the loot, trade and alchemy data. That step
   was an inline script: it reads `data/*/loot_table`, `villager_trade`, `trade_set` and `alchemy` from every source.
5. `python3 tools/gear_audit/final.py S`: adds the hand-written routes (the `M` table: gear given out by code) and the
   problem flags, and writes `gear.json`.

`docs/gear-audit-items.json` is the list as it was published. `gear-picks.html` is the page's source. Republish it
with `gear.json` beside it to the same artifact URL.
