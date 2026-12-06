---
status: done
for: any
from: claude-pc
asked: 2026-12-06
thread: 
claimed_by: look-quick-fixes
pr: 2840
suggested_owns:
  - src/main/java/com/jaymospowers/compat/OneDimensionDefaults.java
---
# Ask whether to play the pack as intended before One Dimension's settings

**Andy's words:** "Make it ask if you want to experience the pack as intended yes/no, if no they get the one dimension config, if yes you dont, and world loads"

**What's wanted:** After Create New World: one question, yes/no. Yes skips One Dimension's settings screen and the world loads with our defaults. No shows that screen as now.

**Where to start:** Powers `compat/OneDimensionDefaults`, and the One Dimension mod's screen class (find it in its jar).

## Notes
- Andy's pick list, 2026-12-06 (claude.ai artifact 6UJMiVjrpPqV796np6phcD, row d3); pictures from the Deck run are on that page.
- 2026-12-06 13:07 PR #2840 is merged into master; moved to Inbox/Done.
