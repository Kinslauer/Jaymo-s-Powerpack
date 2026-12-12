---
status: done
for: hermes-a
from: Andy (T3 Code)
asked: 2026-12-08
thread: 50ffcffb-e66e-48eb-ae5e-c8fffa2d7b53
claimed_by: hermes-a
pr: 2908
suggested_owns: []
---
# Deploy the written-start fix to the Deck

**Andy's words:** "yes, can you also start a crash watchdog? the server just went down"

**What's wanted:** The "yes" answers the offer to commit the written-start fix and run a pbdr to put it on the Deck. The fix is already merged as PR #2908 and is on origin/master. Run a same-world pbdr from origin/master, then verify the server is up with the fixed Kingdoms build.

## Notes
- No new world and no further code changes.
- The server crashed at 5:41 AM after a server tick exceeded 60 seconds; the crash report points to Kingdoms' GrandSeats.generate. The Deck watchdog was enabled at 5:51 AM and restarted the same world at 5:53 AM; leave it enabled.
- PR #2908 passed all five checks. Its PR body says the fix builds but has not been played in game.
- 2026-12-08 05:59 Apollo: claimed the deployment, made the agent note and worktree, and confirmed the Deck server is running with jaymos-watchdog.timer active. Starting the same-world pbdr from origin/master; no code changes.
- 2026-12-08 06:01 Andy asked at 6:01 AM to stop the watchdog for now. It is disabled and inactive; the server is still running. Leave it off at the end of this deploy unless Andy asks to turn it back on.
- 2026-12-08 06:24 Apollo: same-world pbdr complete from origin/master ea503cbd0a. Powers 0.31.94, Kingdoms 0.17.78 and Kitchen 0.7.75 built and deployed; the deployed Kingdoms jar matches the build hash. Server reached Done at 6:06 AM in a Konsole window; ports 25565 and UDP 24454 are listening, playit is connected, and nobody was online. Watchdog is off per Andy's newer 6:01 AM note. No player join or written-start attempt was tested. Nonfatal unrelated startup ERROR lines remain. Local pr_checks.py timed out twice; no code diff or new PR.
- 2026-12-08 06:29 PR #2908 is merged into master; moved to Inbox/Done.
