# Stamina keeps refilling in a fight, players and NPCs
- **NPC stamina** (`NpcStamina`, Andy: "same rule for NPCs"): in a fight the pool refills as fast as out of one, faster again by Endurance (up to half again at 100), with the out-of-fight pauses; it stops only while the NPC swings, has just landed a blow, draws, aims or uses something other than a raised shield, or casts (`Casting.gesture`), and for 0.5 s after.
- **Casting holds a player's wind**: every spell thrown through `Casting.gesture` (bar the Marksman's gun spin) and a spell tome held charging (`Tomes.Tome.onUseTick`) tell Powers' stamina (`PowersCompat.casting` -> `Feathers.act`), so the row doesn't refill in a fight till a moment after.
- Built; not played.
