---
status: running
task: fiery-combat-port
branch: codex/fiery-combat-port
pr:
mods: powers, kingdoms
started: 2026-12-08
owns:
  - docs/FieryCombat-Plan.md
---
# Fiery Combat port

Andy asked Codex to pick up the open Fiery Combat plan. Integration worktree: C:/Users/toopo/wt/fiery-combat-port, based on origin/claude/peaceful-bell-wesn5r.

## Plan
- Two isolated implementation tracks: server combat and ported animation/feedback.
- Independently review, integrate, build, and open reviewable PRs. Beast-specific art remains the separate fiery-combat-beasts task; this port supplies its hooks.

## Notes
- Andy confirmed: hide the parry timing bar; slow movement only during swings.
