---
status: done
task: written-start-fix-pbdr
branch: claude/written-start-fix-pbdr
with: 
pr: 2908
mods: kingdoms
versions: 
started: 2026-12-08
owns: []
---
# Deploy the written-start fix to the Deck

**Task:** Pull origin/master on the Deck, build and deploy the already merged written-start fix from PR #2908, restart the same world, and verify the fixed Kingdoms build. Leave the crash watchdog enabled.

## Plan
- Pull origin/master on the Deck and record the versions and player-facing changes.
- Run the full build and package the server mods without changing code.
- Hold the watchdog during the restart, deploy the new mods, keep the current world, and start the server.
- Verify startup, deployed jars, tunnel, voice configuration, and watchdog state; then release the watchdog hold.

## Notes
- Deployment only: no new code changes, version edits, MODLOG edits, or new PR.
- The server was running when this task started; `jaymos-watchdog.timer` was active and waiting.

## Done
Pending deployment and verification.
- 2026-12-08 05:59 PR #2908 is merged into master; moved to Agents/Done.
