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

## Andy's picks

Sky ships (page 1, 2026-12-27):
- Fly: balloon, cartographer, conquest, farmhouse, fletcher, leatherworker, library, patrol, pirate, skiff, steamer.
- Sail on water: great, light, swift (Solmere's three). Stay moored: cargo, cleric, mason.
- Balloon: "They should drop tnt and dynamite from these and destroying their balloons should cause them to crash, part of why collision is so important"
- Patrol: "Cartographer ship please". Pirate: "Fletcher ship w cannons". Steamer: "Give this the leatherworker ship design".

Space ships (sent in chat, 2026-12-27; page https://claude.ai/artifact/6DpegApZXxNkrU69XFg5d1):
- Space pod: space and sky ("Let it fly nose forward"). Dart, Mule, Wayfarer: space and sky.
- Raiders' hunter: space and sky ("They can land like the raider pods"). Raiders' big ship: space only. Breaching pod: space only.
- Patrol cutter: space only. Solmeri raid ship: space and sky. Solmeri outrider: space and sky. Convoy hauler: space only.
- Raiders' landing pods: space and sky, new design ("Same as strike team but holds more and is larger").
- Patrol pods: space and sky, looks like the Patrol cutter.
- Strike team pod: space and sky, new design ("Like helldiver's drop pods. Thrusters on bottom, they drop in fast and open to up to 4 soldiers").
