# NPCs sprint on stamina they manage; Endurance speeds stamina regrowth in a fight
- **NPCs sprint** (Andy: "i like the slow movement on npcs, but they should also be able to sprint and should have to also manage
  their stamina"): every humanoid NPC with the slow pace (realm folk, guards, kings and lords, camps, the Cordon, villagers and MCA's,
  illagers, witches) keeps its slow walk but sprints (+30%, the player's own sprint) when running for its life (scared, panicking, a
  flee or keep-away goal), hurrying to or from a fire or with a child, or chasing a foe more than 6 blocks off. In reach it drops back
  to its fighting walk. A chasing guard now runs about 4.3 blocks a second (a walking player), someone fleeing about 5.5.
- **NPC stamina**: a pool of 20 (20 seconds of sprinting), +1 per 10 Endurance (at most +10). NPCs get an Endurance by who they are,
  each one 10 either way by its id: rulers, chiefs and the Cordon 60, guards and soldiers 55, raiders, bandits and illagers 50, working
  folk 45, villagers and witches 30, children 25, elders 10. Regrowth: 0.2 a tick out of a fight (full in about 5 seconds), after a
  0.5 second pause; in a fight (a foe, or hit or hurt in the last 10 seconds) 0.1 a tick times (1 + Endurance/100) after 1 second.
  Run dry: the sprint stops, Slowness for 3 seconds, a gasp and puffs of breath, and no sprint until it's 30% back.
- **Rolls cost breath**: a bandit's or assassin's roll out of a blow costs 6, a player's dodge; no roll while winded or with less.
- **Endurance** now also speeds stamina regrowth in a fight by 1% a point (100: twice as fast); its line on the attributes screen
  says so. Jaymo's Powers reads it (`Stats.fightRegen`).
- Two new loading hints.
- Classes: NpcStamina (new), NpcStaminaMixin (new), Emergencies (hurry now asks NpcStamina to sprint), NpcDodge, Stats, OldAge,
  StoryHoldScreen.
- Compile-checked; not played.
