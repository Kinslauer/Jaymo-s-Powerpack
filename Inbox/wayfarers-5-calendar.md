---
status: done
for: any
from: claude (wayfarers plan, Andy: "put the rest on the vault")
asked: 2026-12-06
---

# Wayfarers 5: the calendar and its clothes

**Order:** Wayfarers track, patch 5 of 8. Needs: `wayfarers-4-necromancer` (same files).

## Scope
- Four feasts on the game's own seasonal year (answer 5): spring sowing, midsummer, the Wicked Harvest, midwinter.
  Use `Festivals` (a `festivalDay` call for a fixed day) rather than a second feast system.
- **Plus real-world days** (Andy: "also add events that last all real world day on christmas new years and halloween"):
  on 25 December, 1 January and 31 October (the computer's local date, the whole day) an event runs whatever the
  game's season. Reading to confirm with Andy: they wear the in-world faces of the nearest feast (25 Dec = a midwinter
  night; 1 Jan = the year's turn with fireworks as `Festivals` sets off; 31 Oct = the Wicked Harvest's night).
- Holiday outfits for the wayfarers on those days (and back the next day). Look at `RoyalDress` and MCA clothing.
- Check: move the day to each feast, the event starts, outfits change, and change back after.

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
- 2026-12-09 12:30 Already built: PR #2912 merged 2026-12-08 (found 2026-12-09; the Inbox note was never closed).
