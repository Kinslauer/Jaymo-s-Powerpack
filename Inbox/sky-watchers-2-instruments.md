---
status: done
for: any
from: claude-cloud (Sky-watchers thread)
asked: 2026-12-31
claimed_by: claude-vault-thread
pr: 4639
suggested_owns:
  - 
---

# Sky-watchers 2: what the telescope, sphere, observatory and journal are for

**Andy's words:** He picked everything on "Sky-watchers picks" (2026-12-30).

**Read first:** [[Picklists/SkyWatchers-Plan]] (how it's built, the rules, what's open) and [[Picklists/Sky-watchers pick-list]] (his answers). The pictures and sample lines are in `Picklists/Sky-watchers pick-list.html`.

**What's wanted:** - **See who's on it:** point a telescope at a falling world and look for lit windows, fires or nothing at all, so you know before you go.
- **Count the days:** a reading at an armillary sphere writes how long there is in your Astronomer's Journal.
- **Use the observatory's:** its telescope and sphere work, and the cartographer lets you use them, so you needn't make your own.
- **Keep a page for each one:** the journal remembers every falling world you've watched, who was on it and how it ended.

**Where to start:** `PodScope` (Powers, `power/zfighter/sky/`) already finds a world held in a telescope's view; `Incursion.Kind` says whether it's a living world or a dead one; `SkyWatch.falls` gives how long is left. `kingdoms/src/main/java/com/jaymoskingdoms/astronomy/` has `Measurements` (readings written in the journal), `ArmillaryNet`, `AstronomersJournal` and, on the client, `AstronomersJournalScreen`. `HearthDays` sends the cartographer up of a night.

**Order:** needs `sky-watchers-1-finish-the-open-prs` merged. If it isn't yet, take that card first, or branch from `claude/sky-watchers-callers` once it compiles.

**Check first:** whether the observatory building has a telescope and a sphere standing in it. If not, they need to be put there, in new villages and in ones already built.

## Notes
- 2026-12-31 Claude: handed over on Andy's word ("put all this work on the vault"). Claude's own build is stopped, so nobody else is on this.
- 2027-01-01 07:12 Claimed by Claude (vault thread) on Andy's "continue", 2027-01-01. Branch claude/project-thread-auz7s5.
- 2027-01-01 07:31 PR 4639 is up for both mods. Merging once its checks are green.
- 2027-01-01 07:53 PR 4639 merged 2027-01-01, every check green. Not seen in a running game.
