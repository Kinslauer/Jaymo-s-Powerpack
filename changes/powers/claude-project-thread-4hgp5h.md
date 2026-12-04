# Stamina regrows twice as fast out of a fight, and by Endurance in one
- **Out of a fight** (Andy: "increase the stamina regen across the board outside of combat"): the stamina row regrows twice as
  fast (4 half-feathers a second, empty to full in 5 seconds), and the pause before it starts is half as long (0.5 to 1.5 seconds
  after a move, 0.5 seconds after a sprint).
- **In a fight** ("in combat regen speed is scaled with endurance stat"): as fast as before with no Endurance, up to the
  out-of-fight speed at 100 Endurance (Jaymo's Kingdoms' `Stats.fightRegen`, 1% a point). In a fight is the rule armour repairs
  use (`ArmourWear.inCombat`): hit or hurt in the last 10 seconds, or a hostile mob after you within 16 blocks; looked at every
  half second. Cold and hunger still halve it.
- Classes: Feathers.
- Compile-checked; not played.
