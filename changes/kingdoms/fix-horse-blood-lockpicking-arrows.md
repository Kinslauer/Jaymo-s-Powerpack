# horse menu, villager saddle seating, roaches, bug squash tag, and kneeling door lockpicking
- **Horse menu**: unlocked the Horse slot on the `]` wheel and `EquestrianClient.openWheel()` so `HorseWheelScreen` opens without being gated by `TreeLocks.Lock.WHISTLE`.
- **Mounted villagers**: dropped `AbstractVillager` riders by `0.7 * scale` in `Mounted.seat(...)` when they lack a vehicle attachment offset so they sit in the saddle instead of floating.
- **Roaches**: changed `SmallLife` to spawn roaches beside indoor walls (away from blood/rotten flesh) and steer them toward nearby blood stains or rotten flesh within 12 blocks via `Critter.HoverNearGoal`.
- **Bug squash**: tagged stomped bugs with `jaymoskingdoms.squashed` in `SpiderSquash` so `BladeBlood` skips the redundant lethal-hit spray.
- **Kneeling door lockpicking**: added `Lockpicking.startGame(...)` and wired jail cell doors and shackles (`StoryHard`) to launch the Pin minigame when kneeled with a carried lockpick; adjusted `Locks` so town-locked doors without Lockpicking Prowess do not prompt to kneel before refusing.
- Built; not played.
