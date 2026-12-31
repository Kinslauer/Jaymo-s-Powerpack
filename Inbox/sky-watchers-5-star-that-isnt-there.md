---
status: open
for: any
from: claude-cloud (Sky-watchers thread)
asked: 2026-12-31
claimed_by: 
pr: 
suggested_owns:
  - 
---

# Sky-watchers 5: the star that isn't there (small story)

**Andy's words:** He picked everything on "Sky-watchers picks" (2026-12-30). The page said: "Short ones with something at stake. Nobody sends you out for paper."

**Read first:** [[Picklists/SkyWatchers-Plan]] (how it's built, the rules, what's open) and [[Picklists/Sky-watchers pick-list]] (his answers). The pictures and sample lines are in `Picklists/Sky-watchers pick-list.html`.

**What's wanted:** a hermit gives you an old chart and asks you to find one star on it. You look on a clear night, and it's gone. They ask you to write down the date.

**Where to start:** `kingdoms/src/main/resources/data/jaymoskingdoms/tales/` has the short tales as data, and `StarFolk` / `SkyWatchers` the people who give this one. The caller in PR #4525 already hands out an old chart (`lore/an_old_sky_chart.json`), which this can follow on from.

**Order:** needs `sky-watchers-1-finish-the-open-prs` merged. If it isn't yet, take that card first, or branch from `claude/sky-watchers-callers` once it compiles. Smallest of the four, so build it first.

## Notes
- 2026-12-31 Claude: handed over on Andy's word ("put all this work on the vault"). Claude's own build is stopped, so nobody else is on this.
