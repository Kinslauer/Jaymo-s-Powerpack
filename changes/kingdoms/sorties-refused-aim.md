# server crash when a guard wouldn't join a sortie
- **Crash fixed**: when one or two guards went at a crowd of foes they called idle guards near them, and counted each one
  in even if he wouldn't take up the fight (asleep at a camp's night, a drummer nobody has come at, one keeping a captive,
  or one who had let that player live). If he was then picked to lead, the server stopped with a null foe. Only guards who
  do take up the fight join the band now (`Sorties.band`).
- Built; not reproduced in game.
