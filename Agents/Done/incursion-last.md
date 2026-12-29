---
status: done
pr: 4407
branch: claude/incursion-last
updated: 2026-12-29
---

# Step 11: The last incursion

PR [#4407](https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4407) — open, watching CI checks.

## What's built
- `LastIncursion` persistent Overworld state (`active`, `won`, `sealed`) with threshold of 4 lost worlds (mending one steps back below the threshold) and `/incursion start home last`.
- Runs solo (blocks paired second incursion in `Incursion.begin` and `Comings`), 1.4× push/break resistance (`Blows`), 1.6× champion max health + first-champion callout + +3 street defenders (`Landing`), 2× raid tempo + combined bombers & landing party on last day (`Raids`).
- Win (`Endings.pushedAway` / `broken` / `rulerBreaks`) ends all future incursions (`Comings`).
- Loss (`Endings.struck`) seals the joined land permanently, closing Oskar's way back (`OskarsWay`) and the Gatekeeper's / World Making's way back (`Orchestrator`, `WorldPower`) for that ending only.
- `Aftermath.word` reports last-incursion state at index 13; Kingdoms `SkyTalk` adds `"last_one"`, `"again.done"`, and `"j_sealed"` lines.
- Game test `theLastIncursionComesAfterFourLostEndsThemOnWinAndSealsOnLoss` in `IncursionTests`.

## Not checked
- Not played in-game.

## Notes
- 2026-12-29 16:57 PR #4407 is merged into master; moved to Agents/Done.
