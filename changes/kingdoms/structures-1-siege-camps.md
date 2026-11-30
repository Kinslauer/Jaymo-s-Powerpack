# Structures 1: siege camps in rings; sieges supplied by their camps; victor takes the spoils
- **Camp rings**: raider camps rise in rings of 3 or 4 (filled up over time as the land loads) round a kingdom or castle seat, like quickly thrown-up raid shelters before a siege (`Camps.trySiteGroup`). Illager camps, goblin villages, orc camps, pirate coves and sky coves still come one at a time.
- **Muster**: a war party at its target musters at its own camp for 60 seconds before the first wave, drawing food, timber, iron and arrows from the raider camps within 360 blocks (`Sieges.drawFromCamps`). A siege its camps supplied runs on what it drew: each reinforcement costs 10, so fewer come as it runs short. A siege no camp supplied reinforces as before.
- **A camp cleared mid-siege** halves what the siege has left, and its players are told.
- **Victor takes the spoils**: a won siege takes all of the town's treasury, and with a cart everything in its storehouse. The town's guards and archers break and run from the victors (they can be caught); the town and its land go by the banner on the seat, as before.
- **Clearing a camp** (killing its chief): the camp's land and stores go to the killer's realm, moved out of its chests (what doesn't fit stays there).
- Built; not played.
