# wall stab - drive a blade into a wall to brake a fall
- **Wall stab**: falling with a wall in reach (ahead, left or right) and a blade in the main hand, hold right-click or the guard key (F in combat mode) to dig it into the wall. Blades: daggers, claws, swords, rapiers, greatswords, axes, polearms and spears, tridents, pickaxes and hoes; blunt weapons don't bite. Any solid wall bites, ice too, but not glass or leaves.
- **The bite** brakes the fall hard and takes away all the fall so far; then you grind down slowly for as long as you hold. Only what you fall after letting go counts. No Feathers.
- **Wear**: a tenth of the blade's full durability on the bite, then a twentieth every half second; Unbreaking doesn't help. When it runs out the blade breaks in the wall and you drop (a tinkered tool is left broken, as its own wear does).
- **Marks**: cracks run down the wall and fade; dirt, sand, gravel, leaves and wool are torn out as the blade passes (where you may build). Chips fly off the blade with the block's own dig sound, and on stone and metal it shrieks and sparks.
- **Ledge**: Jump at a ledge's top lets go and pulls you up, as the ledge grab does. You can look around while dug in.
- Mid-fall by a wall the stab beats the weapon's own right-click move and the guard; in open air they work as before.
- Same move as Vanilla+ (Kitchen). Classes: `freerun/WeaponStab`, `freerun/BladeMarks`, client `freerun/WeaponStabClient`; hooks in `LedgeClient`, `GuardKeyClient`, `BashClient`, `HeldInputMixin`.
- The pose (both hands on the hilt overhead) comes in the next change. Built; not played.
