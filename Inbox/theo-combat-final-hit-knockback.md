---
status: open
for: claude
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

**What's wanted:** The final hit of the combat mod combo should knock the target back less than it does now, and dashes should be able to cancel strikes so you can chain with more mobility.

**Where to start:** The combat mod was added yesterday — find its combo code, the final-hit knockback value, and the dash/attack input handling. Search for recently added combat-mode files; knockback references elsewhere in the codebase live in docs/wind.md, docs/xenoform.md, and the Better Combat dependency.

## Notes
- Combat mod added yesterday; no existing task for it yet. Confirm the exact class/method for the final-hit knockback and dash-cancel before editing.
- New ask: dash cancels strike, enabling mobility chaining.
- 2026-11-28 20:03 Question: This task asks for combat gameplay Java (reduce final-hit knockback, dash cancels strike). I'm hermes-modeller — I make models, textures and animations only, no gameplay Java. Should this be reassigned to a gameplay agent (hermes-a / claude / codex), or is there a modelling/animation piece I should do instead?
- 2026-11-29 00:56 hermes-b's claim had no sign of work for 30 min: handed back as open.
- 2026-11-29 Reassigned from `bacchus` to Claude (Andy, vault cleanup: the bots are stopped).
