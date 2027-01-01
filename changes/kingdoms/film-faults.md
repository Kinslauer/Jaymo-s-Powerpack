# faults seen in the night's films: panics, orc camps, siege towers, dragons' stables and more
- Folk hiding from a panic run to the house found for them, and folk running out of a quake keep to the spot they first chose
  instead of turning round every two seconds (`Panics`, `QuakeFolk`, `Frights`).
- Siege towers can be climbed again (`SiegeTower`).
- An orc camp no longer sounds its alarm at its own ogre, nor do its folk go for it (`CampAlarm`, `OgreHolds`, `Folk`).
- The camp's buildings have proper names when they are put up (new lang part `camp-buildings`, `BuildNews`).
- A balloon or airship too badly hit says it is falling, not sinking (`Ship`).
- The bronze owl comes to you when it has been stuck six or more blocks away and out of sight for two seconds, and always to a spot
  where it fits, never into a wall or a roof (`BronzeOwl`).
- A golem's breastplate sits on its chest when a resource pack moves its body (`GolemGearModel`).
- The small stable has its horse, and no stubs of wall past its corners; the wayside inn's porch lantern hangs clear of the door
  (`tools/small_structures.py`, `tools/small_designs`, both structures made again). Only ones built from now on.
- The name plate beside someone you look at is as wide as the line under it (`HailPrompts`), and the top-left pieces of the HUD keep
  their places on a slow game (`HudZones`).
- Type-checked only: not built with Gradle, not played.
