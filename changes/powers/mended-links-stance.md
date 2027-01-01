# putting your weapon away calms a fight again, a spirit guards on F again, and a caught blow shows
Five things went with the old fight on 2026-12-25 without anyone asking for it. They work on the new one now.
- **Standing down**: end combat mode yourself (Tab, its key or the ] wheel), or put your weapon away with Tab's bare hands.
  Your own pets drop the people and animals they were set on and come back to heel. Wild wolves, polar bears and llamas
  angry at you let it go within five seconds, and so does another player's pet whose owner isn't in the fight. It lasts till
  you strike someone (a blow that kills outright counts, an old wound still bleeding doesn't), die, or go back into combat mode. Kingdoms' people listen to it too.
- It won't work on someone you struck within two minutes of calming them, for five minutes. Nor on someone who has seen you
  fight with a shield while you keep that shield in your off hand. A shield bash, throw, slam, charge or uppercut counts.
- Ending combat mode also lowers your guard to the person you were locked on to, so you can talk to them.
- **F with a mana spirit out** (or the Reaper's) is the spirit's guard again, and your own weapon or shield stays down for
  it. While the spirit's guard is broken, nothing comes up. A power that has F for itself keeps it. In combat mode only.
- **A blow caught by an armed enemy** brings its shield or weapon up again, for about half a second.
- Every parry you make is told to Kingdoms again: with a weapon, a shield, bare arms, or the Z Fighter's, Darktide's and
  Arsenal's own guards. An arrow Arsenal turns names nobody, as with every other guard, so the archer far off isn't tired by it.
- `fight/StandDown`, `GuardKey`, `ReflexBlock`, `Guard` (`PARRIED`, `cue`), `FightMode.threatening`, client
  `ReflexBlockPose`, `GuardKeyClient`, `GuardClient`, `FightModeClient`, `HitReactionsClient`. Game tests: `KingdomsAsksTests`.
- Type-checked only: not built with Gradle, game tests not run, not played. The raised arm is the old one to the number, but
  nobody has looked at it beside the new fight's poses.
