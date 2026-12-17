# NPCs running at you throw their weapon's sprint attack
- A person or mob running in at its foe (drawn running: walk gait 0.95+ or sprinting, on the ground) makes the first blow of its combo its weapon's sprint attack from Powers' `SprintAttacks`. It plays that clip, lands a quarter harder, staggers what it hits, and the run pushes it on at the foe, stopping short. Bare-handed, it throws one of the three fist ones (superman punch, flying knee, shoulder charge) at random, since NPCs keep no guard line.
- Not for red (heavy) swings, bind techniques, the off hand's turn, or a Within opponent throwing your string.
- `MobCombat` (Swing.sprint, start/plainBlow pick it, strike/plainStrike stagger, sprintCarry), `PowersCompat.sprintClip/sprintLanded/sprintHarder`.
- Built; not played.
