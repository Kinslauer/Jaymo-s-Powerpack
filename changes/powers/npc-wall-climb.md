# NPCs jump, catch and climb walls like a player
- Andy: "EVERYONE including mobs should have access to the block grab and climb. as long as they are humanoid and otherwise able". Every humanoid mob (villagers, guards, illagers, zombies, skeletons, piglins) with a foe now gets up walls the ways a player does, and plans its path up them (`NpcClimb.reach`, `WalkNodeClimbMixin`):
  - **Jump and catch**: a wall up to 3 blocks is jumped at, the edge caught and hung from a moment, then the pull-up (any armour).
  - **Wall climb**: higher than that, the body clings after the jump and climbs the face hand over hand at the player's no-perk climb speed and grip (0.05 blocks a tick, 60 ticks), plate cutting the grip as it does a player's, then catches the edge and pulls up. About 6 blocks bare or light. Half or more of the armour's load in plate is too heavy: no wall climb.
  - Calm, everyone keeps the old 2-block pull-up, so villagers going about their day still use doors and stairs.
- Seen by everyone (`NpcClimbPose`): arms thrown up in the jump, hand over hand with the knees stepping up the face, the player's hang from the edge, then the player's mantle clip.
- Built; not played. Pathing up tall walls and the new poses are untested in game.
