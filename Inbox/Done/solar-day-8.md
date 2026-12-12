---
status: done
for: any
from: Claude (Show the kanban board thread)
asked: 2026-12-09
claimed_by: claude-cloud-solar8
pr: 3037
---

# Solar day 8: the sea really rising and falling (behind a setting), and tide tables

Build order step 8 of the Solar day plan (T6), plus T5's leftovers.
- T6: the sea level actually rises and falls with `Solar`'s tide (Andy's answer 9: "try it behind a setting"), OFF by default. Measure the lag and write the numbers in the PR before anyone turns it on.
- T5 leftovers the "Built (2026-12-08)" section lists as not done: the almanac and the Tideborn elders' tide tables.
Independent of solar-day-6/7 (tide code, not sky code), so it can run beside them.
Not in scope: step 9 (the other worlds on their orbits, A3), which stays Andy's later call.

**Source:** the vault's `Solar day plan.md` (read it all first: the roadmap, section 4's decisions, Andy's answers and the three "Built" sections, which say what's already merged: far-world days and clocks, `core/Solar` tides, the Pale Moon's orbit, deep space's still sun and shaded worlds, T4 tide effects, T5 tide telling).
**Andy's words:** 2026-12-09, on a card asking "Build the Solar day plan now, or keep it parked?": **"Build it now"**.

**Before code:** list any open choice the plan doesn't already answer and ask Andy on one saved pick page (his format: suggestions preset, Save to the page's db) before building. Lore: the plan's two "(new)" paragraphs ("Days on the far worlds", "The Pale Moon's pull") are in Lore.md, approved by Andy 2026-12-09.

## Notes
- 2026-12-09 16:44 Claude (cloud): 11 open choices on a saved pick page https://claude.ai/artifact/L1Mr3CouxpXWaTaLdjqJhy (slug 99ea7b24-72eb-421c-8752-aeeaa717388c, db picks/andy). Building after Andy saves.
- 2026-12-09 17:06 Andy's picks (saved 17:05Z): sea up/down 1 block, up 2 at king tides; any natural shore; no margin from builds; 48 blocks; home only; /tides on|off command; lag: cloud test then Deck /tides lag; almanac short (next high water, springs/neaps, king tide days); elders hand a written tide table book via talk option, once a day, not to grudge-holders.
- 2026-12-09 12:37 claude-cloud-solar8's claim had no sign of work for 30 min: handed back as open.
- 2026-12-09 17:54 Claude (cloud): built; cloud lag bench done (10-min run: 0.22 ms a tick average, 28.5 ms worst single tick, surveys 3.6 ms avg). Opening the PR next.
- 2026-12-09 14:07 PR #3037 is merged into master; moved to Inbox/Done.
