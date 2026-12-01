---
status: done
task: Butterfingers faction, patch 1 (add the mod, read the jar)
branch: claude/adoring-goldberg-iap78d
with: 
pr: 2402
mods: powers
versions: 
started: 2026-11-29
owns:
  - build.gradle (the Butterfingers packMods line)
  - docs/Butterfingers-Faction-Plan.md ("What the jar says", open questions 6-8)
  - changes/powers/butterfingers-in-pack.md
---
# Butterfingers patch 1

**Task:** Andy: "start on the butterfingers faction". Patch 1 of docs/Butterfingers-Faction-Plan.md (plan is on PR #2397's
branch `claude/aether-port-picks`, copied onto this branch).

## Plan
- Add `curse.maven:butterfingers-1674395:9886805` to packMods with the licence credit.
- Read the jar; write ids, targeting, NPC riding, rail, recipes, config into the plan.

## Notes
- Every machine targets through `SentryTurretBlockEntity.isFoe`; never shoots players or any AbstractVillager, so MCA
  Frostborn troopers are safe from it until patch 3 hooks isFoe (asked Andy, open question 6).
- NPCs crew Cradles through `CradleDocks.board`; Nightjars aren't ridden; `ExoApi.dress` jackets an NPC.

## Done
Butterfingers in the pack with its own recipes, everywhere (future-only is patch 6). Not played.
