# The Graveyard folded into Kingdoms
- **The Graveyard is part of Jaymo's Kingdoms now** (finallion's mod, GPL-3.0, credited in the code and in `licenses/the-graveyard/`): the pack no longer ships it as its own jar. Every graveyard, crypt, haunted house, overrun village, mob, block, the Chronicle and the Corrupted Champion are still there, under the same `graveyard:` ids, so Kitchen's tags and the catacombs, ghoul and gravestone hooks keep working. It still needs VillagersTradingPlus, which the pack still ships.
- **The Corrupted Champion is a Kingdoms boss**: it shows the Kingdoms boss bar (to whoever it is fighting, as other great foes do), gets a first-sight entrance, and is in `c:bosses`. `LichEntity.spawn(level, pos, facing)` raises one for a later boss rush.
- **The Nightmare** hunts the way it did with our old patches, now written into the mob itself.
- **Quieter**: The Graveyard's advancements show as toasts only, never in chat; "a horde has appeared" shows over the hotbar.
- Classes: `com.jaymoskingdoms.graveyard.*` (main and client), `kingdoms/tools/gen_graveyard.py`; `BossBars`.
- Built by CI; not played.
