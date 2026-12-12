# Locked-on swings also hit the other enemies you're fighting
- Andy (Vanilla+, 2026-12-12): "there still seems to be a problem hitting enemies i am not locked onto. I made the change to avoid aggroing your allies in dense combat, but maybe there should be an override for vanilla+".
- The cause: while locked on in combat mode, a swing struck only the locked foe (Andy's Nov 27 rule for Powers). Since 0.8.67 the lock lets go only when you turn more than 10 degrees off it, so an enemy right beside the locked one stayed in the deadzone and every swing passed through it.
- Now a locked-on swing (and its sweep or cleave) also lands on anyone else in its arc you're fighting: a monster, a mob that's after you, or one you hit or were hit by in the last 10 seconds. Everyone else is still spared: villagers, golems and other neutral mobs that aren't after you, pets, your mount and other players.
- Kitchen's combat only runs without Powers, so Powers keeps the locked-foe-only rule.
- `pw.combat.LockedSwings` (`foe`, uses `StrayBlows.fighting`). Server side.
- Built in CI only (this machine can't reach Fabric's maven); not played.
