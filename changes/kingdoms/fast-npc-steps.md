# The quickest NPC moves are for the best fighters
- Andy's picks after a starter foe darted about far too fast. Every burst move now goes by the fighter's step (`FightSkill`):
- **Rolls** (`NpcDodge`): a green bandit never rolls. Trained read 1 blow in 5 and roll at about 9 blocks a second, veterans 1 in 3 at 11, masters half at 14 (as before).
- **Sidesteps** (`MobCombat`): a green fighter never sidesteps. Trained keep their role's chance with a smaller hop (about 7 blocks a second), veterans as before, masters 5% more often.
- **The running blow's lunge** (`MobCombat.sprintCarry`): none for green, two thirds for trained, full for veterans and masters.
- **Full-speed running** (`NpcStamina`): Endurance 60 and a veteran's skill or better; green and trained fighters always run a little slower than a player's sprint.
- **A top speed for each step** (`TopSpeeds`, `EntityTopSpeedMixin`): no person's own move carries it faster than 6 blocks a second green, 9 trained, 11 veteran, 14 master, raised by the same share as a Speed potion, power or stat raises its speed. It's cut on the tick a move pushes off the ground, so a roll, lunge, step-in blow, archer's leap or sprint-jump carries no more through the air. Knockback, blasts, throws, launches, path leaps over gaps (sent off already airborne), riding, water and lava are never cut.
- Built; not played.
