# Old-format data loads again: the server starts, loot tables back
- **The server starts again.** Moog's Structure Lib 4.1.1 (#3498) only rewrites 1.21-shaped data into 26.3's shape
  for packs whose mod depends on it; 3.4.2 did it for every pack. Integrated Villages' swamp and oasis processor lists
  and Luki's Grand Capitals' outpost and swamp hut then failed to parse and the Deck server refused to start.
- The two ports now ship 26.3-shaped data (`ports/legacy_26_3.py`, the same rewrite, run by both `build_port.py`
  scripts: 176 files). Integrated Villages' mangrove stilts were quietly empty too (its pillar list fell back to none).
- `mixin/moogsdata/LegacyDataEveryPackMixin` hands every pack to Structure Lib's rewrite again, so the loot tables of
  Powers, Kingdoms, Kitchen, Nanites and about seventeen other mods (Homesteads, Repurposed Structures, CTOV, Country
  Roads, Bear Minimum, Hearthstead, Seaworthy Boats...) load as they did before 4.1. Skipped without Structure Lib.
- Built; the Deck server start is the in-game check.
