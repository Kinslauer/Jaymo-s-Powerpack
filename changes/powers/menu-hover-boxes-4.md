# menu declutter, wave 4 - one-off screens and shorter item tooltips
- **Item tooltips**: our items' tooltips keep their name and short lines (a count, a charge, a stat, a state); any line longer than 40 letters (what it does, how to use it) waits behind Shift, and a dim "Hold Shift for more" line says so (`UiStyle.foldTooltip`, run after every other tooltip listener, shared with Kingdoms and Kitchen through `tools/ui_style.py`). A tooltip that already has its own Shift line (Tinkers tools' traits) is left as it was. Only our own items: vanilla's and other mods' tooltips are untouched.
- **Affinity pick**: the cells show each power's icon and name; its description is the cell's hover box, and what leaning means is the header's (the box at the bottom is gone).
- **Wounds screen**: a body part's health and state are its hover box; how treating works is the header's (the box at the bottom is gone).
- **Trials**: "how trials work" left the bottom line for the header's hover box. **Rig table**: the map's key (white you, cyan drones...) is the map's hover box, and an empty study list says "Nothing studied yet" with how to study in its box. **Gore reader**: a short subtitle; what gold means and how to change a row is the header's box.
- Kept on purpose: the Codex, the fishing journal, the finisher's question log and the radial wheels.
- Built; not played.
