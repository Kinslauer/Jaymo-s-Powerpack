# Fiery Combat NPC and beast integration
- **NPC combat**: Kingdoms guards, parries, swing recovery and posture use Powers' shared Fiery Combat state through the optional PowersCompat bridge.
- **Beasts and clashes**: direct mob melee joins reciprocal clashes, poise and knockdown vulnerability; older duplicate clash and posture accounting steps aside when the new API is present.
- **Feedback**: NPC shield and weapon guarding state is exposed to the client animation track without a compile-time Powers dependency.
- Built Kingdoms; not tested in game.
