---
status: done
for: claude
from: andy
asked: 2026-11-30
claimed_by: claude-thread
pr: 2530
---

# Evenfall 1: place films for the journal's places

**Andy's words (2026-11-30):** "I'd also like a scene introduction like the gif, for every area and POI that gets logged in your journal." Answers: "anything that is entered in the 'places youve visted' area of the journal", "first of each kind", name "should appear in handwriting", "real time", "track per kind".

**What's wanted:** docs/Evenfall-Picks-Plan.md, "Patch 1: Place films (Kingdoms)". A short establishing drift film the first time each kind of structure is written into the journal's places entry (`JournalLog.note`), built beside `films/BossIntros` and `client/films/BossIntroClient`. The place's name is written on at the end in a new handwriting font, with a music track per kind (the game's own soundtrack, falling back to the biome's music).

Suggested owns: new `kingdoms/.../films/PlaceIntros.java`, new `kingdoms/.../client/films/PlaceIntroClient.java`, `JournalLog.java`, `SceneMusic.java`, the new `font/hand.json`.

## Notes
- 2026-12-01 15:53 PR #2530 is merged into master; moved to Inbox/Done.
