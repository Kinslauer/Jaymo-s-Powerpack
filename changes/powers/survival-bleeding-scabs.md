# survival picks 1 - cuts bleed 6 points then scab, heavy bleeds until stemmed, the bleeding sign counts down
- **Cuts**: a plain cut now bleeds 6 health points in all (half a point every 4 seconds, about 48 seconds) and then scabs over by itself, where it used to close after 30 seconds. Held shut with Hold wound it bleeds slower and takes longer. Lying downed, the cut still runs down at the same pace (the downed lose blood instead of health), so it scabs in the same time.
- **Scabs**: a hard blow (2 points or more) on a scabbed part tears the scab open, blade or not, and it bleeds again from the start. The scab goes once the part has healed whole.
- **Heavy bleeds** never scab or clot by themselves any more: they bleed until they are stemmed (dressings, a windlass or a hot blade). Stumps still crust over after 90 seconds.
- **The bleeding sign** (the potion-like Bleeding effect) now counts down to when your cuts close by themselves. With a heavy bleed or a cut held open it stays without an end.
- Classes: `core/wounds/Bleeding` (CUT_POINTS, SCABBED, ticksToClose), `core/wounds/WoundSigns`. Lang: `wounds.scabbed`, `wounds.scab_torn`.
- Built by CI only; not played.
