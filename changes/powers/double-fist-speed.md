# fists punch twice as fast
- **Fist pace doubled** (Andy, 2026-12-22: "can you double the base fist attack speed?"): a punch now takes 3.5 ticks at Finesse 0 down to 1.5 at Finesse 100 (was 7 to 3), so 3 at Finesse 25 and 2.5 at 50. Nothing is quicker than 2 ticks (one to land, one to come home), so Finesse 75 and up all punch every 2 ticks. Armour, Might, Branching kicks, gassed and whiff recovery still scale from there as before (`boxing/FistPace` SLOWEST/QUICKEST).
- Damage per punch is the same, so damage per second doubles. Wind per punch halves with the pace, so a second of punching costs what it did.
- Half-tick paces carry over to the next punch in styled boxing too (`Boxing` paceCarry), as the string engine's already did; the attack-speed attribute shows the half-tick pace.
- Punch poses can now be as short as 2 ticks so they keep up (`BoxingPoses` QUICKEST_PUNCH 3 -> 2).
- NPC fists match (FistPace.NPC 5 -> 2.5; Kingdoms keeps its own numbers).
- Built; not played.
