---
status: done
task: fiery-combat-port (server track only)
branch: t3/fiery-combat-server
pr: 2909
mods: powers, kingdoms
started: 2026-12-08
owns:
  - Powers server combat classes, server mixins, registrations, wounds and finisher hooks
  - Kingdoms PowersCompat, MobCombat, MobParry, MobShields, MobBlocks, FighterPosture
  - changes/powers/fiery-combat-server-mechanics.md
  - changes/kingdoms/fiery-combat-server-mechanics.md
---
# Fiery Combat server implementation
Dependency 4332aa61cf. No client ownership. No Inbox status changes.

## Shared API contract (implemented)
- `FieryCombat.STATE`: synced `State(long at, int ticks, String action)`; actions `parry`, `perfect_parry`, `clash_win`, `clash_draw`, `recoil`, `stunned`, `finisher`. `event(LivingEntity,String,int)` publishes poses; no combat text.
- `FieryCombat.FeedbackEvent(int entity, Feedback feedback)`: ordered S2C packets to every watcher and the affected player; `Feedback(long at, int sequence, String action, float strength)` stays whole for every event. The client drains its own queue, so co-tick events cannot overwrite each other. Actions: `guard`, `hurt`, `slash_soft/medium/hard`, `blunt_soft/medium/hard`, `swing`, `slam`. Feedback never overwrites STATE.
- `FieryCombat.GUARDING`: synced Boolean. Players follow raised guards; MobShields and MobBlocks set it through PowersCompat, with expiry/cleanup in the living tick.
- `Vulnerable.STATE`: synced `State(long until, String by)`; empty by means everyone, otherwise the parrier's UUID string. `active`, `openTo`, `mark`, `down`; all knockdown routes refresh it, including Downed, Tripped, Kitchen ragdolls, Pounce sprawls and ChronoFlow throws.
- `Grounded`: `active`, `underway`, `exempt`, `begin`, `extend`, `end`; server owns speed and no-jump timing. Slowdown is mid-swing only, never ordinary walking.
- `Poise`: `remaining`, `maximum`, `hit(..., boolean parry)`; no HUD. HyperArmor and ClashPoise use this shared meter.
- Generic LivingEntity/Mob damage hooks cover players, NPCs and beasts. Kingdoms uses PowersCompat reflection only; old BladeLock and armed-only BladeClash do not double-fire when this API is present.

## Verification and handoff
- Integrated client commit `06776129ea4c3f84b22f8c2fc70129bd344f1dcd`, current `origin/master`, and ordered feedback packets. Particle-path review fix head `c8fc957b2f20bbca41cfe8d738c953572efe0aad`; worktree `C:/Users/toopo/.t3/worktrees/Jaymo-s-Powerpack/t3-36212397-96228950d459356a` is clean.
- Combined Powers `clean build` passed (7 tasks); Kingdoms `clean build` passed (8 tasks); both have no test sources. `tools/pr_checks.py` passed for 138 changed files.
- Review round at `f5a457709d`: impact shader now rejects the unset sentinel and negative age; clashes require actual reciprocal targets within two ticks; every transient pose cue uses the ordered packet queue without same-tick deduplication; expired clash cooldown entries are swept.
- Particle atlas fix at `c8fc957b2f`: all 18 frames moved to `assets/jaymospowers/textures/particle/fiery/particle/`; converter and credit use that output. Regeneration succeeded; every one of the 22 IDs in `clash_sparks.json` resolves through `textures/particle/` to a valid PNG, and no old-directory references remain.
- Opened https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2909 against master. At latest check: mergeable, no check runs reported yet on the new head, no PR review threads. No watch. Remaining limitation: no game client/server was run, so combined playback and real network ordering still need playtesting.
- Vault sync remains blocked by the known powerpack_guard case-normalisation defect; this note is updated locally but could not be synced.

## Notes
- 2026-12-08 08:30 PR #2909 is merged into master; moved to Agents/Done.
