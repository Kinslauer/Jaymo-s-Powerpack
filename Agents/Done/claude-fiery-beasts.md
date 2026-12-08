---
status: done
task: fiery-combat-beasts
branch: claude/project-thread-7eehur
with: 
pr: 2926
mods: powers, kingdoms
versions: 
started: 2026-12-08
owns:
  - src/main/java/com/jaymospowers/combat/BeastMoments.java, src/client/java/com/jaymospowers/client/combat/BeastMomentsClient.java
---
# Fiery Combat: the beasts' side

**Task:** Andy's "Humanoids + beasts": every beast and non-humanoid monster gets its own wind-up, guard/flinch,
stunned and knocked-down moments for the Fiery Combat states merged in #2909. Picked up by a Claude project thread
(Reason Art, "Build the fiery mobs track") at Andy's ask, 2026-12-08.

## Plan
- Ask Andy the scope questions as decision cards before any build: approach (code poses vs hand animation), which
  beasts, wind-up timing, knocked-down poses, behaviour beyond poses.

## Notes
- Hooks already on master: `combat/FieryCombat.STATE` (parry, perfect_parry, clash_win, clash_draw, recoil, stunned,
  finisher) and `Vulnerable.STATE` on any LivingEntity; `AttackTells` wind-up glint; `HitReactionsClient` finds
  four-legged parts by name; `DownedBodies` has 2+ downed poses per mob kind; `StaggerPose`.
- The stalled/blocked notes `codex-fiery-combat-port` and `claude-fiery-combat-server` are leftovers: their work is
  PR #2909, merged 2026-12-08 8:06 AM.
- 2026-12-08 Andy answered all 6 (Decisions.md). Built on PR #2926: compiles, pr_checks pass, not played.
- 2026-12-08 22:07 PR #2926 is merged into master; moved to Agents/Done.
- 2026-12-08 22:08 UTC PR #2926 merged on Andy's word.
