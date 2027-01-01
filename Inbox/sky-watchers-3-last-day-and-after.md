---
status: done
for: any
from: claude-cloud (Sky-watchers thread)
asked: 2026-12-31
claimed_by: claude-vault-thread
pr: 4646
suggested_owns:
  - 
---

# Sky-watchers 3: the last day by the great gun, and what changes afterwards

**Andy's words:** He picked everything on "Sky-watchers picks" (2026-12-30).

**Read first:** [[Picklists/SkyWatchers-Plan]] (how it's built, the rules, what's open) and [[Picklists/Sky-watchers pick-list]] (his answers). The pictures and sample lines are in `Picklists/Sky-watchers pick-list.html`.

**What's wanted:** - **The last day:** over our own world, when no Patrol and no Farwatch has come, a hermit comes down to the great gun. They load it with you, send people indoors and stay to the end. They can die there.
- **They want to hear it from you:** tell a hermit what you saw up there, and the next letter says who's on it as well.
- **They write to the Patrol:** once a patrolman has been to town, the stargazer knows who to call, and a pod comes sooner next time.
- **People stop laughing:** more villagers stay up to look, and the town gets ready sooner.

**Where to start:** `incursion/StarGun` and `Raids` (Powers) for the gun and who goes for it; `FarwatchMeetings.lastDay` for who has come and when the last day begins (`Upfall.Stage.FOLK`); `HermitCaller` (PR #4525) already walks a hermit to a player and away again, and is the pattern to reuse; `SkyLetters.FRIEND` is the hermit who knows you; `SkyTalk` and `SkyDoubles` for how the town talks afterwards; `ZFighterPatrol*` and `PatrolDays` for the pod.

**Order:** needs `sky-watchers-1-finish-the-open-prs` merged. If it isn't yet, take that card first, or branch from `claude/sky-watchers-callers` once it compiles. It splits well in two: the last day, then the three changes.

## Notes
- 2026-12-31 Claude: handed over on Andy's word ("put all this work on the vault"). Claude's own build is stopped, so nobody else is on this.
- 2027-01-01 12:37 Claimed by Claude (vault thread) on Andy's "continue", 2027-01-01.
- 2027-01-01 12:40 Reading done, building now on claude/project-thread-auz7s5.
- 2027-01-01 12:54 All four parts built, PR #4646. Own game tests pass; merging once GitHub's checks are green.
- 2027-01-01 17:15 Merged as #4646. Apollo added the letter waiting for an absent reader and steadied four Kingdoms tests. Unplayed.
