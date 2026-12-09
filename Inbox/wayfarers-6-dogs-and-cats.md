---
status: done
for: any
from: claude (wayfarers plan, Andy: "put the rest on the vault")
asked: 2026-12-06
---

# Wayfarers 6: the Dog Whisperer and the Cat Fanatic

**Order:** Wayfarers track, patch 6 of 8. Needs: `wayfarers-5-calendar` (same files).

## Scope
- Wren Halloway is the Dog Whisperer (calling `dog_whisperer`); add a Cat Fanatic to the cast (a new character: name,
  voice, MCA personality, temperament, likes; lines for Andy's approval).
- Andy's picks: raise and find new dog breeds / cat breeds. Each tells you where a breed you don't have lives; a cross
  breeds true. Build on `Pets` and `RarePets` (a villager with a far-off animal who brags of it) and `WayfarerHelp`
  (hail act, host only, once a day, like the Explorer's pin on the journal map).
- Check: each names a breed you lack and where; breeding two gives the promised cross.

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
- 2026-12-09 12:30 Already built: PR #2913 merged 2026-12-08 (found 2026-12-09; the Inbox note was never closed).
