---
status: open
for: any
from: claude-cloud (Graver quests thread)
asked: 2026-12-31
claimed_by: 
pr: 
suggested_owns:
  - kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_night_bell.json
  - kingdoms/src/main/java/com/jaymoskingdoms/NightPlay.java
---

# Graver quests 2: The Night Bell, with the whole town in it

**Read first:** [[Picklists/GraverQuests-Plan]] (where it stands, how it works, his rules) and [[Picklists/Graver-quests pick-list]] (his answers).

**Andy's words:** "most of our quests or domestic and tame, so the gravity the framing gives everything here lends to giving the player a better experience". He picked this as one of the next tales, and "The bell calls everyone in" as a part.

**What's wanted:**
- **The raid, with the whole town in it.** The rope is out of reach, the child goes up the post, and you could catch sight of who lifts the bar.
- **The bell calls everyone in.** At dusk on a tale's night the bell rings, people walk to the square with lanterns and the houses go dark. Build it once, as a move any tale can use.

**Where to start:** the tale's `hold` step is a `defend` step with nothing staged; `eve` before it and `after`, `ringer` and `girl` after it are talk. The rest of the tale is working out who opened the postern, so whatever you could see that night has to agree with every culprit it can roll. Write `docs/tale-notes/the_night_bell.md` first, as the other four have. `AlarmBells` and `BellTime` already know the town's bells.

**A first version of the bell was written and is lost**, since it was never pushed. Nothing of the raid was finished.

**Order:** branch from `claude/last-lantern`, or from master once [[Inbox/graver-quests-1-finish-the-open-prs]] is merged.

## Notes
- 2026-12-31 Claude: handed over on Andy's word ("put all this work in the vault"). Claude's own build is stopped, so nobody else is on this.
