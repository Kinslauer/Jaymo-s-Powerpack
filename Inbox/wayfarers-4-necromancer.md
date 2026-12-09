---
status: done
for: any
from: claude (wayfarers plan, Andy: "put the rest on the vault")
asked: 2026-12-06
claimed_by: claude-cloud-power-parity-thread
---

# Wayfarers 4: death for good, and the Necromancer

**Order:** Wayfarers track, patch 4 of 8. Needs: nothing open (1-3 merged).

## Scope
- Death for good is in (a dead wayfarer is `DEAD` and never comes again); check it holds through relog, and that a
  downed wayfarer isn't counted dead.
- **Margery Crowle (the Necromancer) raises a befriended wayfarer who died.** Andy (answer 4): the raised come back
  Reaper-risen but themselves (memories, likes and friends kept; pale; black smoke), paid in the Reaper's Toll and a
  price from the player. Margery always carries the Reaper (`Wayfarers.Gift.REAPER`). Andy's pick note: she "has a
  reaper spirit, and death magic".
- Read `Reaper`, `Revival`, `Necromancy`, `ForbiddenArts` first: build on them, don't add a second death system.
- Decide (ask Andy, with a recommendation) what "a price from the player" is, and how much Toll.
- Check: kill a befriended wayfarer, ask Margery, pay, they return with their name, hearts and gift.

## For every wayfarer patch
- Plan: `docs/TravellerNPCs-Plan.md` (Andy's answers, and "Patch 1/2/3 as built"). Lore: "Wayfarers" in `Lore.md`.
  Decisions: `Decisions.md` 2026-12-06 (answers, voice approvals and gifts, helper lines).
- Built so far (in master, PRs 2874, 2875, 2877): `Landmarks`, `Wayfarers` (cast, arrival, the stay ask, gifts),
  `WayfarerDays` (pastimes, `client/PastimePose`), `WayfarerHelp` (Champion, Nurse, Explorer, Guide), lang part
  `lang/parts/wayfarers.json`.
- **Lines:** Claude-written fixed text in the wayfarer's approved voice; **Andy approves every new line before it
  ships** (answer 3): put them on an approve/rework page (like https://claude.ai/artifact/GE4ZGqBJg31EfdH2Z3ZDPW) and
  hold the PR until he has.
- Standing rules: no discovery chat text (speech bubbles fine), respect `Introductions.wary`, humanoids go down
  rather than die, no slash commands for player features, hail acts appended at the end of `Hails.Act` (bits max 64;
  56 used).

## Notes
- 2026-12-09 12:29 Already built: PR #2911 merged 2026-12-08 (found 2026-12-09; the Inbox note was never closed).
