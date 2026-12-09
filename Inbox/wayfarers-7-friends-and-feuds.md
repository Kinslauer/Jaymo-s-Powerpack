---
status: done
for: any
from: claude (wayfarers plan, Andy: "put the rest on the vault")
asked: 2026-12-06
---

# Wayfarers 7: friends, feuds, crushes and couples between wayfarers

**Order:** Wayfarers track, patch 7 of 8. Needs: `wayfarers-6-dogs-and-cats` (same files).

## Scope
- Wayfarers grow close to each other (Tomodachi-style drama). Andy (answer 8): crushes and couples are in, **between
  wayfarers only** (players already have MCA's romance).
- Use `Overheard` for scenes and gossip and `Recollections` for what each remembers; don't add a new score.
- Two at the same landmark daily become friends in time; a gift of something one hates to the other's friend starts a
  feud, seen in a scene. Their voices' lines about each other (Andy approves).
- Check: two placed together daily become friends (shortened timer); the hated gift starts a feud.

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
- 2026-12-09 12:30 Already built: PR #2914 merged 2026-12-08 (found 2026-12-09; the Inbox note was never closed).
