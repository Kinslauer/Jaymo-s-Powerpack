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

# Sky-watchers 4: hermits sell a rough chart of an uncharted world

**Andy's words:** He picked everything on "Sky-watchers picks" (2026-12-30).

**Read first:** [[Picklists/SkyWatchers-Plan]] (how it's built, the rules, what's open) and [[Picklists/Sky-watchers pick-list]] (his answers). The pictures and sample lines are in `Picklists/Sky-watchers pick-list.html`.

**What's wanted:** once you have a ship, a hermit sells a rough chart of an uncharted world you haven't found. It gets you near it, not onto it. Their line on the page: “It gets you near it. Near's all I've got.”

**Where to start:** the uncharted worlds are `OuterWorld` in Powers' `power/zfighter/outer/`; `Outer` keeps who has found which, and one is found by coming near it. `StarChartItem` and `Charts` (`power/zfighter/sky/`) are the charts of our own planets; a rough chart is something less than those. `StarFolk` (Kingdoms) has the hermit's shop and talk.

**Order:** needs `sky-watchers-1-finish-the-open-prs` merged. If it isn't yet, take that card first, or branch from `claude/sky-watchers-callers` once it compiles.

**Keep it easy to reuse.** On "Uncharted space picks" Andy also picked ice wardens who sell star charts. The split told to him on 2026-12-30: hermits' charts cover uncharted worlds players can already reach, and the ice wardens' cover the galaxy behind the storm. Whoever builds that will want the same item with another set of worlds.

## Notes
- 2026-12-31 Claude: handed over on Andy's word ("put all this work on the vault"). Claude's own build is stopped, so nobody else is on this.
- 2027-01-01 18:43 Claimed by Claude (vault thread) on Andy's "continue", 2027-01-01 18:42Z.
- 2027-01-01 19:36 Released: Andy stopped the build while Claude was still reading. No code written. Worth knowing: `OuterTrouble` is the nearest pattern for a mark with its own course, and a world is found within 900 blocks of its face (`Outer.SEEN`), so a rough spot has to be further out than that.
