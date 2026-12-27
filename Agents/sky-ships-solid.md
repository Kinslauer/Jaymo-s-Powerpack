---
status: stalled
task: 
branch: claude/sky-ships-solid
with: 
pr: 
mods: Powers, Kingdoms
versions: 
started: 2026-12-27
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/WhatHere.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SolmeriFlight.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/TalkScreen.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterNpcs.java
---
# Flying ships: solid decks, picks page, talk by place

**Task:** Andy: a picks page for which ships fly; decks solid in mid air; "Ask something else" not spoken; work question goes by place, plus "what are you doing here".

## Notes
- Picks page: https://claude.ai/artifact/LFMZfWvvTWCdSSu4ctDq7A (private to Andy). Picks are in its database, one document per ship: `picks/<ship>` with `choice` (fly, sail, moor) and `note`. Blank = as it is now.
- No ship's flying has been changed yet: waits on the picks.
- Worktree `C:/Users/toopo/wt/sky-ships`, not committed.

## Done
Deck, talk and place work built; all 290 Kingdoms gametests pass. Not played.
- 2026-12-27 15:51 No sign of work for 30 min: marked stalled (whoever ran it stopped).
