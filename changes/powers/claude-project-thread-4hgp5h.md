# Stamina regrows half again as fast out of a fight, and by Endurance in one
- **Out of a fight** (Andy: "increase the stamina regen across the board outside of combat"): the stamina bar (the one bar
  sprinting and moves both spend) regrows 1.5 times as fast (3 half-points a second, empty to full in about 7 seconds), and the
  pause before it starts is half as long (0.5 to 1.5 seconds after a move, 0.5 seconds after a sprint).
- **In a fight** ("in combat regen speed is scaled with endurance stat"): as fast as before with no Endurance, rising evenly to the
  out-of-fight speed at 100 Endurance (Jaymo's Kingdoms' `Stats.fightRegen`, 0.5% a point; Endurance 40 is 1.2 times). In a fight is
  the rule armour repairs use (`ArmourWear.inCombat`): hit or hurt in the last 10 seconds, or a hostile mob after you within 16
  blocks; looked at every half second. Cold and hunger still halve it.
- Classes: Feathers.
- Compile-checked; not played.
