---
status: done
for: any
from: Claude (Show the kanban board thread)
asked: 2026-12-09
claimed_by: claude-cloud-board-thread
pr: 3011
---

# Solar day 6: one solar model, Cinder as the evening star, worlds that turn

Build order step 6 of the Solar day plan (roadmap "Step 3"), plus what step 2 left undone.
- A shared solar model (the plan names `power/zfighter/sky/Solar.java`; reconcile with the existing `core/Solar` tide class rather than make a second one) holding orbit sizes, which world circles which and day lengths, answering the sun's direction and size from any world and each world's phase from another.
- The star map, the deep-space sky and the night-sky lights all read from it, so home's sky lights line up with where the worlds hang in deep space.
- Cinder becomes the evening star (Andy's answer 5: "evening works").
- Left from step 2: each world's picture slides round its ball at its own day speed (today only home's city lights turn).
- Check: a test that the sky light's direction from home and the deep-space direction to each world agree at several times.
Do this before solar-day-7 (both edit the sky code).

**Source:** the vault's `Solar day plan.md` (read it all first: the roadmap, section 4's decisions, Andy's answers and the three "Built" sections, which say what's already merged: far-world days and clocks, `core/Solar` tides, the Pale Moon's orbit, deep space's still sun and shaded worlds, T4 tide effects, T5 tide telling).
**Andy's words:** 2026-12-09, on a card asking "Build the Solar day plan now, or keep it parked?": **"Build it now"**.

**Before code:** list any open choice the plan doesn't already answer and ask Andy on one saved pick page (his format: suggestions preset, Save to the page's db) before building. Lore: the plan's two "(new)" paragraphs ("Days on the far worlds", "The Pale Moon's pull") are in Lore.md, approved by Andy 2026-12-09.

## Notes
- 2026-12-09 12:36 2026-12-09 12:37Z claimed by the board thread (cloud). 6 questions on pick page https://claude.ai/artifact/EUuCXFXgRXWgLigXdznfmC (slug 6d2c0d8c-c809-4347-b248-9d0999267973, db picks/andy): Cinder angle, Cinder in deep space, star map motion, Maw/Hollow/Reef on the map, world spin speed, home spin. Build after Andy saves.
- 2026-12-09 12:50 PR #3011 opened (branch claude/solar-day-6-1796820021). Andy saved all suggestions.
- 2026-12-09 08:17 PR #3011 is merged into master; moved to Inbox/Done.
