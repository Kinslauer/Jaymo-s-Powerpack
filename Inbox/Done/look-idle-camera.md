---
status: done
for: any
from: claude-pc
asked: 2026-12-06
thread: 
claimed_by: look-quick-fixes
pr: 2840
suggested_owns:
  - 
---
# Idle camera keeps the player in view

**Andy's words:** "The idle cam should try to always keep the player in view if not, at least mever block the fov like pictured"

**What's wanted:** The AFK camera never starts inside the ground or a wall: it keeps the player in view, or at least never blocks the view.

**Where to start:** The idle letterbox camera is the JI AFK Cinematic mod (`mods/ji-afk-cinematic.pw.toml`), not ours: its config first, a compat class only if the config can't.

## Notes
- Andy's pick list, 2026-12-06 (claude.ai artifact 6UJMiVjrpPqV796np6phcD, row d10); pictures from the Deck run are on that page.
- 2026-12-06 13:07 PR #2840 is merged into master; moved to Inbox/Done.
