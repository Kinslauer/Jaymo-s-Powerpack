---
status: done
for: any
from: claude-pc
asked: 2026-12-06
thread: 
claimed_by: look-switch-clutter
pr: 2847
suggested_owns:
  - 
---
# Switching the look doesn't pile things up

**Andy's words:** Ticked: switching the look piles up a toast, a place title over the chat and a white-bordered bar, and textures look garbled for about a minute.

**What's wanted:** Changing /texturelook or /lowend shows nothing but the change, and the reload doesn't leave garbled textures on screen.

**Where to start:** Powers `client/TextureLook`, `client/LowEndMode`.

## Notes
- Andy's pick list, 2026-12-06 (claude.ai artifact 6UJMiVjrpPqV796np6phcD, row d7); pictures from the Deck run are on that page.
- 2026-12-06 20:44 PR #2847 is merged into master; moved to Inbox/Done.
