---
status: open
for: any
from: Claude (Show the kanban board thread)
asked: 2026-12-09
claimed_by: 
pr: 
---

# Solar day 7: the sky seen from each far world

Build order step 7 of the Solar day plan (roadmap "Step 4"). Needs solar-day-6 merged first.
- On the Pale Moon, home hangs in one place in its black sky, waxing and waning.
- On the Verdant World the blue giant hangs fixed (lore already says so); its sea stands high and doesn't turn.
- The sun drawn at its true size for each world's distance (a scale mixin on the sun, like Kingdoms' `MoonSkyMixin` for the moon): bigger at Cinder, smaller at Glacia.
- The Verdant's sun strength and the Warrior-born's night strength (`ZFighterSunMoon`) count under any world's open sky by that world's own day, not only home's.

**Source:** the vault's `Solar day plan.md` (read it all first: the roadmap, section 4's decisions, Andy's answers and the three "Built" sections, which say what's already merged: far-world days and clocks, `core/Solar` tides, the Pale Moon's orbit, deep space's still sun and shaded worlds, T4 tide effects, T5 tide telling).
**Andy's words:** 2026-12-09, on a card asking "Build the Solar day plan now, or keep it parked?": **"Build it now"**.

**Before code:** list any open choice the plan doesn't already answer and ask Andy on one saved pick page (his format: suggestions preset, Save to the page's db) before building. Lore: the plan's two "(new)" paragraphs ("Days on the far worlds", "The Pale Moon's pull") aren't in Lore.md yet; the board thread asked Andy to approve them on 2026-12-09; add them to Lore.md as approved if Decisions.md shows his yes, otherwise as (new).
