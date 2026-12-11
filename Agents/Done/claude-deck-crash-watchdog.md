---
status: closed
task: Deck server crash watchdog and incident response
branch: claude/scavenger-empty-meat-particle-crash
with:
pr:
mods:
versions: Powers 0.28.64 / Kingdoms 0.14.32 / Kitchen 0.7.19 on the Deck
started: 2026-11-28
owns:
  - .tmp/deck-crash-watch/
---

# Deck server crash watchdog

**Task:** Watch the Jaymo's Powers server on the Steam Deck for crashes, preserve and diagnose incident logs, resolve operational problems, and coordinate a reviewed code fix and PR when needed. Never merge automatically.

## Plan

- Monitor the remote server log and process state without running a second automatic restart loop.
- Preserve each incident's crash report, rotated log and current log under `.tmp/deck-crash-watch/`.
- Diagnose the root cause and delegate code work through the project's harness fallback chain.
- Review evidence and PRs; deploy only with Andy's approval.

## Notes

- At 7:48 PM the server was running and listening on TCP 25565.
- Youth's `deck_watch.py` runs on the PC (verified active at 8:00 PM), not as a Deck service. It detected the 7:17 PM crash and restarted the server successfully at 7:19 PM. Claude's watcher observes and diagnoses only; it never auto-restarts.
- First incident: 7:17 PM server tick crash from `Scavengers$EatMeatGoal.tick` constructing an item particle with an empty stack. Logs preserved under `.tmp/deck-crash-watch/2026-11-28_191727/`; fix task is `scavenger-empty-meat-particle-crash`.
- Andy explicitly directed that no work be delegated: Claude handles the watchdog, diagnosis, fix and PR in this session. The pending Hermes request was stopped and the crash task is claimed by `claude-pc`.

## Done

Paused at Andy's request. The reusable skill is `.claude/skills/deck-crash-response/` (with a read-only monitoring script). The crash Monitor, dynamic-loop wake-up and unfinished local PR checks were stopped. Youth's independent automatic restarter remains running.

The fix remains on `claude/scavenger-empty-meat-particle-crash` at `c36f4efaf0`; Kitchen and root Deck builds passed. No PR was opened, and nothing was merged or deployed. Incident evidence remains in `.tmp/deck-crash-watch/2026-11-28_191727/`.
- 2026-11-29 The watch was stopped by Claude Code for low PC memory; restart it with the crash-watchdog skill.
- 2026-12-09 05:15 Andy: "close it" (no PR for the scavenger meat particle fix branch). Closed and moved to Agents/Done.
