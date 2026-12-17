# people hold a guard line, and change it by skill and habit
- Anyone who raises a blade or a shield in a fight (a person with a guard hand) holds a high, middle or low guard line through Powers' `GuardStances`, drawn on their raised guard.
- **Habits**: each person rolls their own from their UUID. That covers a favourite line, how many hits make them move, how late they move, how stubborn they are, how readily a master follows your aim, and how soon they drift back.
- **Green** fighters hold their line; some change it on a whim now and then, some never.
- **Trained and up** move to cover a line you keep hitting, a beat late: trained 2-3 hits and 14-30 ticks, veteran 1-2 and 8-18, master 1 and 5-12.
- **Masters** also read where you aim.
- **Open line**: a blow there can't be parried and isn't caught by passive blocks, unless they hold a shield.
- **Covered line**: the guard's parry window is 2 ticks longer and the guard-down parry chance is x1.5.
- `NpcGuardLines` (new, from `FightStances.aiStep`/`clear`), `MobParry`, `MobBlocks.dealt`, `PowersCompat.guardLine/lineAgainst/lineOpenness`.
- Built; not played.
