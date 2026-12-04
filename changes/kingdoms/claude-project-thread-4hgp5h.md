# NPCs sprint on stamina they manage; Endurance speeds stamina regrowth in a fight
- **NPCs sprint** (Andy: "i like the slow movement on npcs, but they should also be able to sprint and should have to also manage
  their stamina"): every humanoid NPC with the slow pace (realm folk, guards, kings and lords, camps, the Cordon, villagers and MCA's,
  illagers, witches) keeps its slow walk, and so do the humanoid monsters (grown zombies of every kind, skeletons of every kind,
  piglins) their own pace. All of them sprint (+30%, the player's own sprint) when running for their life (scared, panicking, a flee
  or keep-away goal), hurrying to or from a fire or with a child, chasing a foe more than 6 blocks off (in reach they drop back to
  their fighting walk), and, for villagers, when late: their day says work or bed and the job site or home is still over 16 blocks
  off. Never riding, swimming, asleep, down, bound, using an item or holding a bow or crossbow. A chasing guard runs about 4.3 blocks
  a second (a walking player), someone fleeing about 5.5, a zombie about 3.9.
- **Fleet fighters** (Andy: "some guards can be just as fast as you"): fighting folk (guards, archers, rulers, the Cordon, MCA's
  guards) with 60+ Endurance sprint +48% instead: about 5.6 blocks a second chasing, a sprinting player's pace. Armour already tires
  a player's sprint, so the lighter or longer-winded one gets away.
- **NPC stamina**: a pool of 20 (20 seconds of sprinting), +1 per 10 Endurance (at most +10). NPC Endurance by who they are, each
  one 10 either way by its id: rulers, chiefs and the Cordon 60, guards and soldiers 55, raiders, bandits and illagers 50, working
  folk 45, villagers and witches 30, children 25, elders 10; zombies and skeletons 40, wither skeletons 55, piglins 50, brutes 60.
  Regrowth: 0.15 a tick out of a fight (full in about 7 seconds) after a 0.5 second pause; in a fight (a foe, or hit or hurt in the
  last 10 seconds) 0.1 a tick times (1 + Endurance/200) after 1 second.
- **Running dry**: the sprint stops, Slowness for 3 seconds, a gasp and puffs of breath (not the undead), and no sprint until 30%
  is back. One time in 3 (Andy: "some also do option 2 to give you an opening. it should be random") it stops dead instead, doubled
  over (stunned, crouched) for 2 seconds, even mid-fight. Never a king, lord or chief (a boss would spend a stun resistance).
- **Rolls and parries cost breath**: a bandit's or assassin's roll costs 6, a player's dodge; no roll while winded or with less.
  A player's parry of an NPC's blow takes 5 from it (Andy: "successful parries should restore your stamina and drain theirs"; the
  player's own refund, 2 or 4 for a perfect parry, was already there).
- **Endurance** now also speeds stamina regrowth in a fight by 0.5% a point (100: half again as fast, the out-of-fight speed); its
  line on the attributes screen says so. Jaymo's Powers reads it (`Stats.fightRegen`).
- Two new loading hints.
- Classes: NpcStamina (new), NpcStaminaMixin (new), Emergencies (hurry now asks NpcStamina to sprint), NpcDodge, Stats, OldAge,
  PowersCompat (stun), StoryHoldScreen.
- Compile-checked; not played.
