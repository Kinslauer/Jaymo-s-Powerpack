---
status: in-review
task: start-deck-crash-watchdog-2026-12-08
branch: none (operational task)
with: 
pr: 
mods: 
versions: 
started: 2026-12-08
owns:
  - Deck ~/jaymos-server watchdog timer and runtime server state only; no repository files
---
# Start the Deck crash watchdog

**Task:** Turn the existing Deck `jaymos-watchdog.timer` back on, verify it is enabled and active, and if it restarts the crashed server, verify a fresh `Done (` line before reporting it up.

## Plan
- Read the current combined Deck/server/watchdog state.
- Run the existing `watchdog.sh on`, then read back `watchdog.sh status` and the server process/log state.
- Report any refusal or `GAVE UP` without changing safety limits. No code, mod, world, deployment or PR changes.

## Notes
- The prescribed standalone vault sync was blocked twice by the existing guard path-case defect; the task claim itself succeeded.

## Done
The Deck watchdog is `enabled, active`. The already-running server had been restarted by the watchdog at 08:27:40 AM and logged a fresh `Done (1.573s)!` at 08:28:33 AM; PID 772713 was running with seven minutes uptime when checked at 08:34:49 AM. No refusal or `GAVE UP`; one restart of the three allowed in 120 minutes. Operational task only: no code, mods, world or PR changed.
