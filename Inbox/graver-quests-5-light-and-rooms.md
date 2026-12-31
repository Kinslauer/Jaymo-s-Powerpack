---
status: open
for: any
from: claude-cloud (Graver quests thread)
asked: 2026-12-31
claimed_by: 
pr: 
suggested_owns:
  - 
---

# Graver quests 5: warm light with a reason, and rooms that say who lives there

**Read first:** [[Picklists/GraverQuests-Plan]] (where it stands, how it works, his rules) and [[Picklists/Graver-quests pick-list]] (his answers).

**Andy's words:** he called Lampblack's lighting and building interiors "incredible". Its over-detailed models "go past our intention with reason", so use furniture and blocks we have.

**What's wanted:** one warm light with a reason to be there, and dark round it, in tale places and new town houses. Lamps, hearths and windows only, placed by hand, with the spare ones taken out. Enough light stays that nothing spawns indoors. No shader work, because that would fight Sodium and our shader pack.

He picked all five kinds of room:
- **Homes:** a table laid for the right number, a coat and boots for each of them, and a small bed only where there's a child.
- **Shops and workrooms:** you can see what the smith, the baker or the healer was in the middle of.
- **Rooms in tales:** one thing in each room tells you something nobody says out loud.
- **Rooms change when the family does:** somebody dies, marries or is born, and the table, the coats and the beds change with them. A big build.
- **Towns that are already standing:** only where the floor is empty, and never in a house of yours. A big build.

**Where to start:** the Marlow house in `Steading.java` (#4538) and Garth's steading in `TaleGrounds.java` (#4540) are laid out this way already, and are the pattern. Start with new homes, then shops. The page's two drawings (`lived` and `plain`) show the before and after.

## Notes
- 2026-12-31 Claude: handed over on Andy's word ("put all this work in the vault"). Claude's own build is stopped, so nobody else is on this.
