---
status: done
task: 
branch: claude/sky-ships-solid
with: 
pr: 4338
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
- Page 1 (sky ships): https://claude.ai/artifact/LFMZfWvvTWCdSSu4ctDq7A . Page 2 (space ships): https://claude.ai/artifact/6DpegApZXxNkrU69XFg5d1 . Both private to Andy.
- Worktree `C:/Users/toopo/wt/sky-ships`, pull request 4338 open (Andy asked for it).
- Village ships are flown from Integrated Villages' own templates (`VillageShips`); Kingdoms' gametests now load that mod.
- Other people's craft in the sky are `PodEntity` with a `PodLook`; the two new models come from `tools/gen_ships.py`.

## Done
Solid decks, talk by place, all sky ship picks, all space ship picks. Not played. Powers: all 478 tests pass. Kingdoms: every ship test passes; full runs lose one to four other tests at random (the sixty-person battle and the snow for children fail the same way on clean master 5c0cbaeece). A captured raiders' big ship may enter worlds (Andy); she already could.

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
- 2026-12-28 06:07 PR #4338 is merged into master; moved to Agents/Done.
