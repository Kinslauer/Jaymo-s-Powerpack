---
status: done
for: any
from: Claude (Show the kanban board thread)
asked: 2026-12-09
claimed_by: claude-cloud-board-thread
pr: 3033
---

# Solar day 7: the sky seen from each far world

Build order step 7 of the Solar day plan (roadmap "Step 4"). Needs solar-day-6 merged first.
- On the Pale Moon, home hangs in one place in its black sky, waxing and waning.
- On the Verdant World the blue giant hangs fixed (lore already says so); its sea stands high and doesn't turn.
- The sun drawn at its true size for each world's distance (a scale mixin on the sun, like Kingdoms' `MoonSkyMixin` for the moon): bigger at Cinder, smaller at Glacia.
- The Verdant's sun strength and the Warrior-born's night strength (`ZFighterSunMoon`) count under any world's open sky by that world's own day, not only home's.

**Source:** the vault's `Solar day plan.md` (read it all first: the roadmap, section 4's decisions, Andy's answers and the three "Built" sections, which say what's already merged: far-world days and clocks, `core/Solar` tides, the Pale Moon's orbit, deep space's still sun and shaded worlds, T4 tide effects, T5 tide telling).
**Andy's words:** 2026-12-09, on a card asking "Build the Solar day plan now, or keep it parked?": **"Build it now"**.

**Before code:** list any open choice the plan doesn't already answer and ask Andy on one saved pick page (his format: suggestions preset, Save to the page's db) before building. Lore: the plan's two "(new)" paragraphs ("Days on the far worlds", "The Pale Moon's pull") are in Lore.md, approved by Andy 2026-12-09.

## Notes
- 2026-12-09 16:40 2026-12-09 16:40Z claimed by the board thread. 5 questions on https://claude.ai/artifact/91beTN35fkxwBbqq7H4Vr6 (slug 40de75e2-dcfc-4444-98b7-69b2ed086647, db picks/andy): moon in far skies, sun size, Verdant sun off-world, deep space sun, Warrior night. Also fixing MoonHomeSky + VerdantSkyClient lighting by home's 24000 day (should be the world's own day).
- 2026-12-09 19:02 PR #3033 is merged into master; moved to Inbox/Done.
