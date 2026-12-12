---
status: done
task: fiery-combat-port
branch: codex/fiery-combat-port
pr: 2909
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

- Both Claude implementation delegates failed on the weekly usage limit (reported reset Dec 12, 1pm America/New_York). Awaiting Andy's authorization to switch provider. Animation checkout retains untracked converter/assets; server checkout has no uncommitted edits. No completed implementation build or PR verified.

- Andy authorized continuing with Codex after the Claude limit. Replacing both failed delegates with Codex tracks; original partial assets retained for reuse.
- Replacement Codex server and client delegates launched in isolated T3 worktrees. Integration branch update to origin/master deferred: its index.lock is held while a git status process is active; no lock removed. Resume integration after tracks finish.
- 2026-12-08 05:46 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-12-08 05:49 Andy said to continue. Both existing tracks resumed on the current Kimi provider with their partial work preserved. The prescribed vault sync is blocked by the guard's path-case defect, so this update is local until that is fixed.
- 2026-12-08 06:37 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-12-08 21:40 UTC Marked done on Andy's OK: this run's work landed in PR #2909 (merged 8:06 AM).
