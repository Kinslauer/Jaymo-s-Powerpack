# Kingdoms' classes and skills in a folder of their own
- **Nothing changes in play.** 83 loose classes moved out of the first package, by subject (tools/kingdoms_subjects.txt), into `player/skills`: the classes, their skill trees, perks, stats and points.
- 324 classes, methods and fields that only neighbours could use are public now, since those neighbours are a folder away. Names Powers and Kitchen know them by follow, and so do the two scripts that read or write these classes.
- Built, not played.
