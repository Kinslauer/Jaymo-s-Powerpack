---
status: done
for: any
from: claude (wayfarers plan, Andy: "put the rest on the vault")
asked: 2026-12-06
---

# Wayfarers 8: more characters (toward 24), the Stupid voice, a musician

**Order:** Wayfarers track, patch 8 of 8 (content; can be split into several PRs). Needs: `wayfarers-7-friends-and-feuds`.

## Scope
- Andy (answer 9): 24 characters by the end; 6 now (7 after patch 6). Add the rest to `Wayfarers.CAST` with their
  voices' lines (Andy approves each voice before it ships).
- The **Stupid** voice comes with the seventh character it fits (the only voice not yet written).
- A **musician** wayfarer (Andy's pick "musician NPCs play music"): at a music hall today anyone plays a note-block
  tune (`WayfarerDays.PLAY`); the musician could play the Bards' real songs (`Bards`).
- Each new character's calling, gift (spirit/Valor/Reaper, `Wayfarers.Gift`) and likes; ask Andy for gifts as he gave
  them for the first six.
- Loose ends from patches 1-3, if not done elsewhere: fixed skins for named wayfarers (they're MCA random looks now);
  `HearthDays` lots registered as landmarks; whether spirits fight for wayfarers (FolkSpirits casts only for court
  wizards and hermits).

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
- 2026-12-09 12:31 Already built: PR #2915 merged 2026-12-08 (found 2026-12-09; the Inbox note was never closed).
