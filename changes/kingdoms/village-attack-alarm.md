# village attack alarm - the cry goes round, chores drop for a fight, risen dead drawn in a real outfit
- **Why a village slept through its massacre** (Andy's clips, the blighted dead risen at night): MCA's villagers and
  guards keep the foe they fight in their brain's attack memory, never as a target, and nearly every chore asked only
  the target. A villager in a fight still counted as free: the burial kept steering their feet every 5 ticks while they
  tried to fight ("re-planning its path, 10 new paths in 3 s"), Jade said "Burying the dead", and the brave, who never
  take fright, had nothing else to stop them. The free-or-fighting checks now use `Comrades.target` (Routines.idle,
  NpcTasks, Undertakers, Gravediggers, Sextons, Bearers, FireAlarm).
- **Chores drop for danger** (`Frights.threatened`): anyone fighting, hurt, frightened, panicking, with word of an
  attack, or with a monster within 12 blocks in sight puts down a burial, a body they're carrying, mourning or washing
  a guard. A monster corpse with a monster within 24 blocks of it waits till it's gone.
- **The cry** (`Frights.cry`, the fire alarm's way of passing word): a person struck or killed by a monster in a
  settlement cries out (or whoever saw it), as does a villager who sees a monster that hurt someone in the last 30 s.
  Everyone within 20 blocks hears it, wakes if asleep, and cries it on 0.75 to 2 s later until the whole village has it.
  The village bell rings (sound only) and is heard 40 blocks round it. Who has the word: guards and iron golems turn on
  the monster nearest them, and every guard within 96 blocks of the bell is called once per 20 s
  (`AlarmBells.alarm`); the brave go to where it was cried and fight what they see there (TakeCover); everyone else
  goes home (within 64 blocks, else away from it) and stays in while the monsters are about, a parent fetching their own
  child, and one who meets a monster on the way runs from it. After 10 s with no monster within 48 blocks of where it
  started, the nearest villager says it's over. New lines in the `attack-alarm` lang part.
- **Risen dead in a real outfit**: a plain villager or zombie villager with one of our trades (the blight's risen dead
  pick one at random, a Cloudwright in the clip) had no outfit art and wore the missing-texture checks. It's now drawn
  in the vanilla trade that works with the same sound (a Cloudwright as a shepherd), else the nitwit's
  (`ProfessionStandInMixin`).
- Andy's question page on the open points (who flees or fights, how far the word carries) is out; answers may change
  these numbers in a follow-up. Built; not played.
