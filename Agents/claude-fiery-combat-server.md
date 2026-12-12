---
status: done
task: fiery-combat-port (server mechanics track; the parent thread owns the umbrella task and its status)
branch: t3/fiery-combat-server-mechanics
pr: 2909
mods: powers, kingdoms
started: 2026-12-08
owns:
  - src/main/java/com/jaymospowers/combat/** (server side: Guard, Stagger, ClashPoise, HyperArmor, new Vulnerable, Poise, Clash, Grounded, FieryCombat)
  - src/main/java/com/jaymospowers/compat/ComboClashCompat.java and compat/mixin/** (server)
  - src/main/java/com/jaymospowers/core/finisher/Finishers.java, core/wounds (only the knocked-down hooks)
  - src/main/java/com/jaymospowers/mixin/** and src/main/resources/jaymospowers.*.mixins.json (server mixins/configs)
  - src/main/java/com/jaymospowers/JaymosPowers.java (registration only)
  - kingdoms/src/main/java/com/jaymoskingdoms/{PowersCompat,MobParry,MobCombat,MobShields,MobBlocks,FighterPosture}.java
  - changes/powers/fiery-combat-server-mechanics.md, changes/kingdoms/fiery-combat-server-mechanics.md
---
# Fiery Combat port: server mechanics track

**Task:** Andy's picks 1, 3 and 4 of `docs/FieryCombat-Plan.md`, server side: grounded swings (slowed walk, no jump
mid-swing), per-weapon guard shares, Vulnerable (parry and every knocked-down path, crits, finishers), poise from armour
folded into the existing posture, melee clash for players, NPCs and beasts. Kingdoms: `PowersCompat`, `MobParry` and the
server integration. Andy (via the parent thread) confirmed: hide the parry timing bar (`Guard#showPower` output removed)
and slow only mid-swing, ordinary walking unchanged.

Not mine: client Java, animation and audio assets (the other track), the umbrella task status.

## Plan
- New server classes in `combat/`: `Vulnerable`, `Poise`, `Clash`, `Grounded`, `FieryCombat` (client-facing state and events).
- Hooks into `Guard`, `ClashPoise`, `Stagger`, `ComboClashCompat`, `Finishers`, the knocked-down paths.
- Kingdoms reaches them through `PowersCompat` (reflection, as always).

## Notes
- Dependency (`docs/FieryCombat-Plan.md`, `ports/fiery-combat`) came in through master (#2907) before I started.

- Claude delegate stopped at weekly limit. File ownership released to replacement Codex server track with Andy's authorization; no uncommitted server edits at handoff.
- 2026-12-08 21:40 UTC Marked done on Andy's OK: this run's work landed in PR #2909 (merged 8:06 AM).
