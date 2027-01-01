---
status: done
for: any
from: claude-cloud (Graver quests thread)
asked: 2026-12-31
claimed_by: 
pr: 4541
suggested_owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/NightPlay.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Lamplight.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Steading.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TaleGrounds.java
  - kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_lantern_that_went_out.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/tales/what_the_well_was_promised.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_wolf_in_the_wood.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_last_lantern.json
---

# Graver quests 1: fix the Lantern, then merge the four open pull requests

**Read first:** [[Picklists/GraverQuests-Plan]] (where it stands, how it works, his rules) and [[Picklists/Graver-quests pick-list]] (his answers).

**Andy's words:** "most of our quests or domestic and tame, so the gravity the framing gives everything here lends to giving the player a better experience". He picked The Lantern That Went Out to go first, all the way.

**What's wanted:** three nights at the mound that you really keep, then the well, the wolf and the first night in the Hearthkeeper's shelter. All written, and every check passes. The films found faults that the checks don't.

1. On `claude/lantern-nights` (#4535), fix the four numbered faults in the plan's "Faults, none fixed". The first matters most: near a town the lamp fills itself, so the girl can't be lost and the night asks nothing of you.
2. Film it again and look. In the "lost" film the lamp should go out, the girl should walk them down, and the step should end as `third_lost`.
3. Fix the cut-off aim line, and hold back tips and town chatter during a watch.
4. Merge each branch into the next (#4535, #4538, #4540, #4541), so the fixes reach them all.
5. Film the well, the wolf and The Last Lantern too. Nobody has seen those run.
6. When every check is green, take each out of draft and merge in that order, as merge commits.

**The lamp fault reaches #4541 as well:** The Last Lantern uses the same `lamp` move.

**Don't start this over.** The stack holds about 3,500 added lines, with game tests.

**Pull requests:** #4535, #4538, #4540, #4541. The `pr:` line has the last one, so the card closes when all four are in.

## Notes
- 2026-12-31 Claude: handed over on Andy's word ("put all this work in the vault"). Claude's own build is stopped, so nobody else is on this.
- 2026-12-31 19:11 PR #4541 is merged into master; moved to Inbox/Done.
