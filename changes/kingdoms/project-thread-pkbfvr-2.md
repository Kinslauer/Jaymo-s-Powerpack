# guided first hour: it changes with you
- **The keeper adapts** at the ring: miss a block, parry or dodge three times (her blow lands, or a parry only blocks) and she
  stops, shows it on a straw man in a short scene, and comes slower after. Get it with no miss and she says so, and the next
  lesson asks for its move once.
- **"I know this"**: on a later life she offers to skip the fire and the ring lessons you did before (a step's `remember`,
  kept through every life, `lived:` to ask).
- **One of four interruptions**, rolled each time: the hen thief, a wolf at the hens (kill it, or let it back off), a fire in
  the new woodshed behind the ring (put it out, or it burns), or a hurt traveller at the gate (bind their arm, or turn them
  away). Each choice is marked.
- **Payoffs in town**: whoever greets you heard from the keeper you were coming. A spared thief has work there and thanks you;
  a killed one, someone asks you about it. A short last scene from the square ends the hour.
- **The road**: a carter with a split wheel and a cut arm. Bind it and he gives you a ride to the edge of town (the scene ends
  in the dark and you're set down there), or walk on.
- **Early morning**: a guided start moves the day on to early morning when nobody else is in the Overworld.
- **New lessons**, done not told: combat mode on and off and standing down (first at the ring), hailing the keeper before you
  leave the house, boiling water and cooking at the yard fire, grabbing and kicking after the dodge, carrying and searching
  the thief if he dies, and the journal opens once as you take the road ("write it down").
- Engine: lesson steps `show`, `praise`, `lesson=done|waited`, looked-at lessons (`ready.holster`, `body.carry`, `cook.cook`,
  `fire.out`); cast `cut` and `same_as`; foe `yields`; cutscene `ride_to`/`ride_with`, `toward` as two places; scene op
  `fire`; step `journal_open`; `TrainingPartners.slow`. `tale_check.py` knows them all.
- Built; not played.
