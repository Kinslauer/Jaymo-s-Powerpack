# Kingdoms' animals, woods, hunters, monsters and bosses in folders of their own
- **Nothing changes in play.** 117 loose classes moved out of the first package, by subject (tools/kingdoms_subjects.txt): `world/animals` (32), `world/woodland` (21), `world/hunters` (33), `monsters` (21) and `bosses` (10).
- 558 classes, methods and fields that only neighbours could use are public now, since those neighbours are a folder away. Names other mods and notices know them by follow.
- `tools/kingdoms_move.py` did it, and does the next ones: it reads who uses what with `tools/KingdomsRefs.java`.
- Built, not played.
