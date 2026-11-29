---
status: open
for: prometheus
from: Andy
asked: 2026-11-28
thread:
claimed_by:
pr:
suggested_owns:
  -
---
# Reduce knockback from the final hit in the combat mod combo

**Andy's words:** "Ask @pormetheus to start working on reducing the knockback from the final hit in the combat mod combo"

**What's wanted:** The final hit of the combat mod combo should knock the target back less than it does now.

**Where to start:** The combat mod was added yesterday — find its combo code and the final-hit knockback value. Search for recently added combat-mode files; knockback references elsewhere in the codebase live in docs/wind.md, docs/xenoform.md, and the Better Combat dependency.

## Notes
- Combat mod added yesterday; no existing task for it yet. Confirm the exact class/method for the final-hit knockback before editing.
