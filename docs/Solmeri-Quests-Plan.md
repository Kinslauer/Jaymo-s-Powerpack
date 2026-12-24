# Plan: four quests about the Solmeri

Andy, 2026-12-24: "can you make a quest revolving around the solmeri?" Answers from
https://claude.ai/artifact/5Vuuys1TamBdKqkQdj5Q9f (all four stories ticked, no notes). Built: The Unanswered Letter
(its words: https://claude.ai/artifact/X3jEoBpZsjsQPgQkSfFAKu), The One Who Came Down
(https://claude.ai/artifact/N3MBdvGmku9KuZ6T6PnxT1), The Child Who Fell (https://claude.ai/artifact/Jh197eMbZW5KCJbVDB8xAd)
and The Ones Who Carved the Sea (https://claude.ai/artifact/6gQzZgFU99o4LW7CwAEmkS). The people:
`docs/Hidden-World-Plan.md`. Their golden arms and heritage: `docs/Solmeri-Heritage-Plan.md`. The tale format:
`docs/StoryQuests-Plan.md`, section 3.

## The Unanswered Letter (long)
Andy's picks: it begins when you see the arm turn gold; it can begin at any time, and the last part waits until you can reach the sky;
the stone gives a direction, not a mark on the map; about a week of game days in five parts with rests between; three endings; it gives
leave to stay on Solmere (no duel needed, the throne still has to be won) and the letter itself; the ending changes what comes later;
the one with the golden arm chooses their own way, and what you told them matters.

1. **The arm.** Raiders or a beast come at an ordinary town. Someone there is frightened and their arm turns gold in front of you. They beg
   you not to tell, and want to know what they are. Their family has kept a letter nobody ever opened.
2. **The burnt city.** The letter's seal leads to a ruin. There was no battle. The tables were cleared before it burned.
3. **The riders.** The last camp of those who came to ask for help, and why they never went home.
4. **The sky.** A stone in the ruin shows where the city's people went: a direction. You still have to look, but in the right part of the sky.
5. **Solmere.** Nobody there has been told that anyone asked. The ruler knows. You hold the proof.
   - *Read aloud in the square*: the Solmeri know the truth.
   - *Given to the ruler*, and you keep quiet.
   - *Burnt unread.*

Afterwards the one with the arm stays home and stops hiding it, or goes to Solmere with you.

## The One Who Came Down (short)
A quiet, very strong farmhand is a Solmeri warrior who ran away. Two others come looking. Hide them, hand them over, or help them fight.

## The Child Who Fell (middling)
A small child with golden hands drops out of the sky into a haystack, bragging and frightened. Take them home, to a people who attack
visitors.

## The Ones Who Carved the Sea (middling)
On Solmere. Someone who helped carve the ring wants one last thing brought up from its floor before they die.

## How they are built
- The Unanswered Letter: `the_unanswered_letter.json`; `GoldenHand` (Tamsin's hand, where she is, what becomes of her), `BurntCity` (the
  gate, tower, stone table and riders' camp, one a world) in Kingdoms; `SolmereHearing` (the way there, the hearing, the ruler, the endings) in Powers.
- The One Who Came Down: `the_one_who_came_down.json`; `DobsWall` (the barn, the wall and how far along it is, the cart on his shoulder) and
  `CameDown` (what the two mods ask each other) in Kingdoms; `SolmereCameDown` (the bodies of the two, the fight in the field, the four
  endings, Dob at home on the farm, his throw, who is met on Solmere) in Powers. He is an ordinary villager until the fight or the ending,
  then one of the Solmeri in his own clothes (`CameDown.PLAIN_TAG`). A farmer who is a woman tells it, to a player with a power.
- The Child Who Fell: `the_child_who_fell.json`; `HayYard` (the haystack, barn, low wall, hay cart and calf, and where each day finds her) in
  Kingdoms; `SolmereChild` in Powers. On the way home she is kept as a record on the player who takes her (`With`: name, look, how far
  along) and her body is made again on their back (`Perch.BACK`) wherever they are, so no change of world, pod or relog loses her. While she
  is with them `SolmereVisitors.crossed` is false and their day waits. Her house is the nearest home of ordinary people to where they came
  down (`homes.json`), the gate the nearest warriors' post. If she stays she grows up on the farm in 20 days and never fights.
- The Ones Who Carved the Sea: `the_ones_who_carved_the_sea.json` in Kingdoms (journal and steps only); `SolmereBell` (Harrod, the bell, his
  night, the three endings and what everyone says after) and `SolmereStreet` (the drowned street, cut into the pit off the north shore, block
  164, 19, -573) in Powers. One story to a world (`SolmereBell.Story`, kept on Solmere), shared by everyone in the tale. Harrod sits at
  189, 63, -534; his bed is at 214, 64, -481; the square is the crossing at -54, 66, -360. The far shore is looked for north of him by the
  shape of the land. He dies two or three days after, once nobody is near.
- The Overworld parts are tales of the usual kind (`data/jaymoskingdoms/tales/`). Names already taken: `the_deserters_coat`,
  `the_deserters_toll`.
- Steps on Solmere need new code: `Tales.place` finds only Overworld places. Powers answers places that start with `zf:`
  (`ZFighterTales.place`) and steps that say `"do": "zfighter"`, so the parts on Solmere go through those.
- The arm turning gold needs Gravitas on an ordinary villager (`Gravitas`, Kingdoms), thin and at the hands, shown while they are afraid.
- **How the letter ended** is kept in one place, `SolmereLetter` (Powers, `power/zfighter/solmere`): not yet, read aloud, given to the ruler
  or burnt unread, and which player chose it (`SolmereLetter.fate`, `by`). The ships' coming to the Overworld (part 3 of `docs/Hidden-World-Plan.md`) reads it from there.
  Only "read aloud" means that the Solmeri know: some of them refuse to come, and one warns that player before a ship arrives.

## Order
After Gravitas on the Solmeri: the letter's first four parts, then Solmere and the endings, then the farmhand, then the child, then the ring (all built).

## Settle before building
- The words of each tale, which are Andy's to read before they go in.
- What is wanted from the floor of the ring, and why the riders never went home.
