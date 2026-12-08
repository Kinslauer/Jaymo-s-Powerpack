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
- 2026-12-08 06:23 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- Server track committed `fbc1a2ab05dd5690389eb376bfff4081f0e1d689`; Powers and Kingdoms clean builds and pr_checks passed, with no in-game run. Animation/feedback is still running and has been given the final server API. Integration and independent review remain. Vault sync is still blocked, so this update is local.
- Client track committed `06776129ea4c3f84b22f8c2fc70129bd344f1dcd`; its clean Powers/Kingdoms builds, pr_checks, PAL import and audio/particle validation passed, with no in-game run. Integration has started on the server thread, including fixing co-tick FEEDBACK events being overwritten. Independent review remains. Vault sync is still blocked, so this update is local.
- Combined PR #2909 opened at head `5c47573c29ac081381e0c5e9f27212eaf77b9163`; feedback now uses ordered whole-event packets and a client queue. Powers/Kingdoms clean builds and pr_checks passed; no in-game run. Independent review is running; all five GitHub checks passed. Vault sync is still blocked, so this update is local.
- Independent review requested four fixes: impact-shader sentinel overflow, reciprocal/two-tick clash targeting, lossless packet delivery for pose-triggered feedback, and RESTING cooldown cleanup. The integration track is fixing all four on the same PR. Vault sync is still blocked, so this update is local.
- All four fixes were pushed at head `f5a457709d7068de954e29ab1f379879f14a99cd`; local clean builds and pr_checks passed. A fresh independent re-check is running; all five GitHub checks passed, with no in-game playtest. Vault sync is still blocked, so this update is local.
- The re-check passed all four fixes but found all 18 particle sprites outside Minecraft's particle-atlas root. Moving the generated frames and converter output to `textures/particle/fiery/particle/` on the same PR, then another fresh review. Vault sync is still blocked, so this update is local.
- Particle-path fix pushed at `c8fc957b2f20bbca41cfe8d738c953572efe0aad`: all 18 frames are under the atlas root, all 22 sprite IDs resolve and old references are gone. Clean builds and pr_checks passed; fresh review running, all five GitHub checks passed, no in-game playtest. Vault sync is still blocked, so this update is local.
- Final independent review passed at `c8fc957b2f20bbca41cfe8d738c953572efe0aad` with no findings; all five checks green and no unresolved threads. Ready for Andy's merge, not playtested in game. Vault sync is still blocked, so this update is local.
- Andy said "merge"; PR #2909 merged into origin/master as `59f355ef11`. Finished worktrees removed where clean; the old untracked animation stash remains untouched, and one server folder remained locked after its git worktree entry was removed. Vault sync is still blocked, so this update is local.
- 2026-12-08 08:30 PR #2909 is merged into master; moved to Agents/Done.
