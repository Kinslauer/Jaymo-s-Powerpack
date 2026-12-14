# sword twirl re-keyed in Blockbench
- **Swords' second hit** (`combo_sword`: every vanilla sword, and Armory weapons built on it) now plays `sword_twirl_slash_bb`, the twirl re-keyed in Blockbench: the wind-up into the coil eases out, so it settles for an instant before the cut instead of sliding into it at one speed. Same moves and hit timing otherwise.
- **Blockbench player swings**: `tools/blockbench/player_swings.py` (seed a swing from its Emotecraft file through PAL's own loader, export it back with the beginTick/endTick block Blockbench drops, `--check`), `tools/blockbench/pal_item_preview.js` (a Blockbench plugin that turns the held item as PAL does), the rig in `art/player_swings/player_swings.bbmodel`.
- Built and checked against PAL's loader; not seen in game.
