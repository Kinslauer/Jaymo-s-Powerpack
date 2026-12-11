---
status: in-review
for: hermes-a
from: Tiv | 417 (Discord, Dashboard thread)
asked: 2026-12-08
thread: 1569107033607643388
claimed_by: hermes-a
pr: 
suggested_owns: []
---
# Start the Deck crash watchdog

**Andy's words:** "can you start a watchdog?"

**What's wanted:** Turn the existing Deck `jaymos-watchdog.timer` back on and verify that it is enabled and active. If it restarts the crashed server, verify a fresh `Done (` line before reporting the server up. Report any refusal or `GAVE UP` rather than changing its safety limits.

## Notes
- This is Andy's explicit new request and supersedes his 6:01 AM request to leave the watchdog off.
- Operational task only: no code changes, mod changes, new world, deployment or PR.
- Use the existing Deck watchdog procedure in `references/deck-server.md`: `watchdog.sh on`, then read back `watchdog.sh status` and the server log/process state.
- Youth filed the current crash separately as `server-crash-2026-12-08-0825`; do not fold diagnosis into this task.
- 2026-12-10 21:55 Claude (board pass 2026-12-10): operational task, finished 2026-12-08 (watchdog enabled and active, fresh Done line at 8:28 AM, no GAVE UP). No PR to review: done.
