# The Armory harpoon is a sensible size and held like a spear

- **Smaller in the hand.** The Armory harpoon was drawn a little over four blocks long and is two and a half now, with the fist on the shaft and the head leaning forward instead of standing bolt upright. The left hand no longer holds it lying on its side.
- **Why it was so big:** `tools/polearm_lengths.py` measured a cube model by the side of its box, and the harpoon is drawn corner to corner, so "three blocks" came out at over four. The script now measures from tip to butt, sizes a weapon about the middle of the fist, and has a length of its own for harpoons (`HARPOON`). No other weapon's size changes.
- **For a new harpoon model:** put it in, set its grip with `display()` in `tools/blockbench/display.py`, and keep its row in `polearm_lengths.py`. Kingdoms and Powers each have their own copy of the model; the Storm Harpoon follows Kingdoms'.
- In flight, on the ground and in the inventory it looks as it did. Checked in drawings from several sides; not seen in the game.
