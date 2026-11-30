---
status: running
task: hunters-road-3
branch: claude/hunters-road-3
with: 
pr: 
mods: kingdoms, kitchen
versions: 
started: 2026-11-30
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/monsters/corpse/
  - kingdoms/src/client/java/com/jaymoskingdoms/client/monsters/CorpseEatersClient.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/corpse-eaters.json
  - kitchen/src/main/resources/data/jaymoskitchen/monster_organs/ (this patch's monsters)
  - changes/kingdoms/hunters-road-3.md, changes/kitchen/hunters-road-3.md
---
# Hunter's Road 3: corpse-eaters

**Task:** Andy, 2026-11-30: "start hunter's road 3". Plan section 3 of `Picklists/HuntersRoad-Plan.md`, rows B1 B5 B6 B7
F1 F2 (grave-gnawers and their leader, bloated dead, grave-brute, bone-burrowers, nests, old bones), on the models
from #2331.

## Plan
- Follow #2377 (Hunter's Road 4) for layout: `monsters/corpse/` package, one client class, kind tags, organs, eggs.
- Lore.md (new) paragraphs before code.

## Notes
- Small hooks expected outside owns: Monsters.java (register), JaymosKingdomsClient (one line), kind tags.

## Done
