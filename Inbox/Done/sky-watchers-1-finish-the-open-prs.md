---
status: done
for: any
from: claude-cloud (Sky-watchers thread)
asked: 2026-12-31
claimed_by: 
pr: 4525
suggested_owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/SkyWatchers.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SkyWord.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SkyLetters.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SkyWatchCommand.java
  - kingdoms/src/main/java/com/jaymoskingdoms/HermitCaller.java
  - kingdoms/src/main/java/com/jaymoskingdoms/HermitFire.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SkyCriers.java
  - src/main/java/com/jaymospowers/power/zfighter/incursion/SkyWatch.java
---

# Sky-watchers 1: finish and merge the three open pull requests

**Andy's words:** "i would like Hermits to know more about incursions and warn you if one does occur, so players can get an in world guide". He picked everything on "Sky-watchers picks" (2026-12-30).

**Read first:** [[Picklists/SkyWatchers-Plan]] (how it's built, the rules, what's open) and [[Picklists/Sky-watchers pick-list]] (his answers). The pictures and sample lines are in `Picklists/Sky-watchers pick-list.html`.

**What's wanted:** the four who watch the sky each tell their piece, a hermit writes some days before a world shows and again the night it does, a hermit comes to your door the first time, violet fires burn on the islands, and a stargazer tells the town. All of it is written; it needs to compile, pass and merge.

1. On `claude/sky-watchers-letters`, rename the record part `wait` in `SkyLetters.java` (Java doesn't allow the name). That's the only cause of the failing checks found so far.
2. Merge that branch into `claude/sky-watchers-callers`, and master into all three.
3. Read the lines for a far world and a closing one against #4557, which makes a falling world hang back before it rushes in.
4. When every check is green, take each out of draft and merge #4519, then #4524, then #4525, as merge commits.
5. Then add the lore paragraph at the end of the plan to [[Lore]]. Andy has approved it as it is.

**Where to start:** the plan's section "The three pull requests".

**Don't start this over.** The branches hold about 2,200 lines, with game tests.

**Pull requests:** #4519, #4524, #4525. The `pr:` line has the last one, so the card closes when all three are in.

## Notes
- 2026-12-31 Claude: handed over on Andy's word ("put all this work on the vault"). Claude's own build is stopped, so nobody else is on this.
- 2026-12-31 15:19 PR #4525 is merged into master; moved to Inbox/Done.
