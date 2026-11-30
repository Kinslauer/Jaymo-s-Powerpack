---
status: in-review
task: hunters-road-3
branch: claude/hunters-road-3
with: 
pr: 2428
mods: kingdoms, kitchen
versions: 
started: 2026-11-30
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/monsters/corpse/
  - kingdoms/src/client/java/com/jaymoskingdoms/client/monsters/CorpseEatersClient.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/corpse-eaters.json
  - kitchen/src/main/resources/data/jaymoskitchen/monster_organs/ (this patch's monsters)
  - kingdoms/src/main/java/com/jaymoskingdoms/DeadWord.java
  - changes/kingdoms/claude-hunters-road-3.md, changes/kitchen/claude-hunters-road-3.md
---
# Hunter's Road 3: corpse-eaters

**Task:** Andy, 2026-11-30: "start hunter's road 3". Plan section 3 of `Picklists/HuntersRoad-Plan.md`, rows B1 B5 B6 B7
F1 F2 (grave-gnawers and their leader, bloated dead, grave-brute, bone-burrowers, nests, old bones), on the models
from #2331.

## Plan
- Follow #2377 (Hunter's Road 4) for layout: `monsters/corpse/` package, one client class, kind tags, organs, eggs.
- Lore.md (new) paragraphs before code.

## Notes
- Small hooks outside owns: Monsters, JaymosKingdomsClient, Bearers (hurry), Undertakers.walk(pace), FireAlarm.townsfolk (package),
  BossBars (brute), LivingEntityHealMixin (grave rot), KitchenCompat (sinceDeath/decayTicks public), StoryHoldScreen (hint 300),
  kind/shovel/pickaxe/scavengers tags, render_type on the five #2331 block models.
- 2026-11-30 Built: kingdoms and kitchen `gradlew build -x test` pass. Not committed: this PC has no git identity; asked Andy.

## Done
Everything in plan section 3 except old bones in ruins (caves only) and elders telling fears (herbalist already does).
Seven Lore.md (new) paragraphs. Not played; runServer not booted.
