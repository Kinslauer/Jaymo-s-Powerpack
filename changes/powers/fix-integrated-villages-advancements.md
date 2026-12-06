# The server starts again with Integrated Villages: its advancements read in 26.3's shape
- **Fix:** with the TaCZ start crash fixed, the dedicated server stopped next at "Registry Loading": all 13 Integrated
  Villages "find this village" advancements were still in 1.21's shape ("condition" for the loot condition's type, a
  list for "player", "location" unqualified), which 26.3 can't read, and a broken advancement stops a server.
  `build_port.py`'s `clean_advancement` now writes them as vanilla 26.3 does (`nether/find_fortress`): one
  `"type": "minecraft:entity_properties"` condition with `"minecraft:location"`. `dist/` has the 13 files rewritten by
  that function; nothing else in the jar changed (every other entry compared byte for byte).
- The port's 163 loot tables have no old-style conditions; its template pools use Integrated API's own conditions.
- Not reproduced on a dedicated server: the next Deck deploy is the check. The full `build_port.py` run wasn't
  repeated here (needs numpy), only its advancement step.
