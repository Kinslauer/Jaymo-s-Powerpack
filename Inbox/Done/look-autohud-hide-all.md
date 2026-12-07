---
status: done
for: any
from: claude-pc
asked: 2026-12-06
thread: 
claimed_by: look-quick-fixes
pr: 2840
suggested_owns:
  - src/client/java/com/jaymospowers/client/compat/
---
# AutoHud on hides everything

**Andy's words:** "Autohud should hide everything if it is on"

**What's wanted:** With AutoHud on, every HUD piece hides until it matters: ours (thirst drops and the rest) as well as vanilla's.

**Where to start:** Powers `client/compat/AutoHudToggle`, `AutoHudCrosshair`; the waking shot showed thirst drops with no hotbar or hearts.

## Notes
- Andy's pick list, 2026-12-06 (claude.ai artifact 6UJMiVjrpPqV796np6phcD, row d6 (first half)); pictures from the Deck run are on that page.
- 2026-12-06 13:07 PR #2840 is merged into master; moved to Inbox/Done.
