# ground stab - dig a blade into the ground against a push
- **Ground stab**: on your feet with a blade in the main hand (the same ones the wall stab takes), hold right-click or the guard key as a push lands and the blade digs into the ground: you skid only a fifth of the push and stay on your feet.
- **What it stands against**: plain knockback, a heavy's push, shoves, bashes and kicks. A stagger still makes you reel and a ragdoll throw still throws you. A push cut short doesn't slam you into a wall either.
- **Wear**: a twentieth of the blade's full durability per skid, Unbreaking no help; a blade that runs out breaks.
- **Marks**: a scraped line along the ground under the blade that fades over a few seconds, with chips, the block's own dig sound, and sparks and a metal shriek on stone.
- Holding the keys takes nothing from them: the guard and the weapon's own right-click work as before.
- Classes: `combat/GroundStab` (hooked into `WallBang.knocked`), client `combat/GroundStabClient`; marks from `freerun/BladeMarks`. `GroundStab.addBracer` lets other mods' fighters dig in too.
- Same move as Vanilla+ (Kitchen). Built; not played.
