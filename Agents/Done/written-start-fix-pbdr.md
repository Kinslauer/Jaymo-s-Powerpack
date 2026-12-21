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
- Andy's newer 6:01 AM instruction says to leave the watchdog off. It is disabled and inactive; the deploy hold is released.
- Full `sh ./gradlew build packageModpack` passed on the Deck. The deployed Kingdoms 0.17.78 jar's SHA-256 matches the just-built jar.
- `tools/pr_checks.py` was attempted locally twice but did not finish (180 s and 600 s timeouts); this deployment has no tracked code diff and no new PR.
- Startup reached `Done`; unrelated nonfatal ERROR lines remain from Combo Clash's early config callback, missing data fixers, and Unloaded Activity's azalea handling.

## Done
Deployed origin/master at `ea503cbd0a` to the Deck: Powers 0.31.94, Kingdoms 0.17.78 (the written-start fix from PR #2908), Kitchen 0.7.75. The same `world` is running in a Konsole window; port 25565 is listening, the playit tunnel is connected, voice chat is on UDP 24454 with the expected public host, and online mode plus the whitelist remain on. Nobody was online for the restart. Patch notes are at `~/jaymos-src/modpack/patch-notes-0.31.94.md`.

Not tested in game: no player joined, and the written-start flow was not exercised after deployment. Watchdog is off as Andy requested at 6:01 AM.
- 2026-12-08 05:59 PR #2908 is merged into master; moved to Agents/Done.
