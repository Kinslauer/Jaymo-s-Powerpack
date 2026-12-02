---
status: done
task: every non-boss humanoid folk still made becomes an MCA villager
branch: kingdoms/folk-to-mca-sweep
with: 
pr: 2366
mods: kingdoms
versions: 
started: 2026-11-28
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/Slaves.java
  - kingdoms/src/main/java/com/jaymoskingdoms/McaCompat.java (handOver, mayHandOver, joinGoblins only)
  - kingdoms/src/main/java/com/jaymoskingdoms/McaBridge.java (guardOf, slaveOf, joinGoblins, reconcile slave branch only)
  - spawn sites in GoblinVillages, OrcCamps, PirateCoves, IllagerSites, Outliers, KingdomEvents, BanditCamps, TreeSites, GrimSites, Camps
---
# Folk to MCA sweep

**Task:** Andy (clip 2026-11-28 8:18 AM): "all humanoid mobs that arent bosse should be mca btw idk why these folk are still running around". Find every place a non-boss humanoid folk is still made and make it an MCA villager, keeping its role.

## Plan
- McaCompat.handOver: one hand-over at spawn for raiders/greenskins/pirates (raider), guards/archers of any side (guardOf), goblin slaves (slaveOf).
- Folk tick: catch-all hand-over for folk from before, at peace (mayHandOver), after the existing role hand-overs.
- Slaves run on villagers too (Workers.step).

## Notes
- Bosses (roles with a boss bar: chief, goblin king, orc warchief, pirate captain, warlord) left as they were.
- Frostborn troopers (Powers) belong to the other session.

## Done
Merged as PR #2366 (CI green: Kingdoms, Powers, Kitchen builds, pack start check). Not played.
