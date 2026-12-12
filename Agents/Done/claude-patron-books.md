---
status: done
task: Patron books on followers, as loot, and a Commandments page on H
branch: claude/patron-books-followers-loot
with: 
pr: 3305
mods: Kingdoms
versions: 
started: 2026-12-12
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/PatronBooks.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Commandments.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Services.java
  - kingdoms/src/main/java/com/jaymoskingdoms/FaithMutters.java
---
# Patron books on followers, as loot, and a Commandments page on H

**Task:** Andy: patron books stop appearing on the player; followers of a patron carry them; they're found as loot; a
Commandments page on the H menu to read them again after reading.

## Plan
- Stop the gives: Commandments.sworn, Patrons.met (shrine), Patrons.storyStart (devout).
- PatronBooks: follower books via NpcPockets.fill (decided once, kept through rolls); chest loot by place's patron.
- (Andy 2026-12-12 changed it) no H page; FaithMutters village lines; Services morning services ringed by guards; Truth lore book page on before the many.

## Notes
- Lore placement added to Lore.md as (new) "The patrons' books".

## Done
- 2026-12-12 17:27 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-12-12 23:21 PR #3305 is merged into master; moved to Agents/Done.
