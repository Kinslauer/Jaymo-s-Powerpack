# Saint's own sounds for Stegonaut, Atroxiia, Varasuchus and Ignivorus
- Leon Saint's permission covers his sounds too, so the four dragons on Saint's art now sound like Saint's Dragons:
  steps, wingbeats, grumbles and attack sounds keyed in Saint's animations play as the animation reaches them
  (`SaintsSounds.keyframe`, on every controller), a move with no keyed sound plays Saint's sound for it as it starts
  (`SaintsArt.Species.moveSounds`, from the renderer), and hurt, death and Atroxiia's idle grumbles are Saint's. The
  ender dragon growl, ravager steps and ravager death are gone from them. Varasuchus's animations still name Nulljaw's
  sounds; they're played as Varasuchus's own.
- 108 sound files copied unchanged into `sounds/saints/<species>/`, events `saints.<key>` added to sounds.json with
  Saint's volumes and ranges (`kingdoms/tools/import_saints_art.py` now copies sounds too). Credits updated.
- Built. Not played: no subtitles yet; the move sounds are matched by name.

# Raevyx, the storm flyer, on Saint's own art
- New dragon `jaymoskingdoms:raevyx_dragon` (`RaevyxDragon`, `RaevyxAnimations`, `SaintsArt.RAEVYX`): Saint's Dragons'
  Raevyx model, animations, hides (plain, female, night gold) with their glowing sheets, and sounds, copied unchanged;
  its spawn egg icon is Saint's Raevyx egg. Moves and numbers after Saint's MIT code: a lightning beam (its breath, R
  ridden) that runs on its own charge (about 3.5 s, back in about 20 s), chain lightning off its bite (G ridden), a dive
  impact when a swoop strikes at speed, horn gore, a ground rend, a roar that strikes its foe with lightning and dazes
  them, and once a fight, when hurt, it calls a thunderstorm and is supercharged for a minute (double lightning damage).
- It leaves players be until hurt. It comes flying over meadows, windswept hills, groves, cherry groves and savanna
  plateaus (`has_raevyx_dragon`) in Overworld thunderstorms, once someone has killed a dragon. Mutton is its favourite;
  Stormborn bond twice as fast. `/kingdom dragon raevyx [tame]` for ops.
- `WindDragon.swooped` hook (a wild swoop that struck); `DragonStorm.chain` and `DragonStorm.sparks` for other storm moves.
- Fixed the doubled `actionTicks` the branch merge left in `WindDragon` (it failed the Kingdoms build).
- Built. Not played: the seat and mouth come from Saint's bones in his idle pose, so a rider may sit a little off while
  it hovers; no beam meter on the HUD yet.
