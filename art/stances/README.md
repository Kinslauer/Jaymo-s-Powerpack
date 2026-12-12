# Weapon stances in Blockbench

The eleven weapon stances of our own (dagger, claw, axe, mace, haft, staff, halberd, poleaxe, spear, pole_one, dual),
with their rest and guard, the breathing idle, the windup before a string's first blow and the recovery after a blow.

To open one: in Blockbench, open `stance_player.geo.json` (a Bedrock model on Fiery's rig), then File > Import
Animations and pick the stance's `.animation.json`. GeckoLib reads the same two files.

`tools/gen_weapon_stances.py` writes these files and the game's clips, so it stays the source: change the numbers there
and run it again (an edit made only in Blockbench is overwritten the next time it runs).
