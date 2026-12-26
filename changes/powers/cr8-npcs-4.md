# Monsters and better fighters
- Added three switches in `fight.properties`, all off to begin with: `monster_blows`, `fighter_skill` and `zombie_lunge`.
- `monster_blows`: a monster's claws, jaws or fists come along the limb its own model has, so a wolf bites low and an enderman reaches high. Your guard meets them there, a live blade can clash with them, and a wall takes them.
- The game's own monsters wind up for a moment before they strike, and miss if you've moved away. Their hardest blows (10 damage or more) are red: a guard still takes them, but only a precise parry turns them. Other monsters' blows that hard are red too, but have no red warning of their own yet.
- `fighter_skill`: armed monsters and people fight by how good they are. Better ones read where your stroke is coming and move their guard, snap parries, use more of their weapon's strokes, strike round your guard, feint, and answer a parry at once.
- `zombie_lunge`: zombies, zombie villagers and husks a few blocks off crouch under a violet star and leap. A held guard won't stop it: parry it and they drop at your feet, dodge it and they sprawl past.
- Monsters with no measured limb strike at the height they did before.
- Not played in a client.
