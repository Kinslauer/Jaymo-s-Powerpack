# Future fighters fixes: strike-team gunners fire, gunners loot and get their fists back, magazines stack
- **Strike teams**: armed androids and troopers landed in the Overworld now shoot, close in and reload; before, only gunners in the future were driven, so most of a team stood still (`FutureFerals.tick`).
- **Gunners**: every gunner scavenges rounds from the fallen and re-paths toward a moving foe; about half never did (their timers missed the every-other-tick gun pass) (`FutureGuns.every`). A gunner whose gun is snatched or knocked away gets its melee back.
- **Magazines**: an empty magazine stacks to 6 again, as meant (it was stuck at 1) (`GunGear.fill`). A TaCZ ammo box is no longer taken for one loose round when loading a magazine or by a looting gunner (`GunGear.looseRounds`).
- **Tracer lights** no longer send block updates: a tracer shot can't bring a gravel ceiling down or pulse observers.
- **Troopers**: their palm blast now looks like the Rig's own (`MagicFx` beam and blast). A trooper kept for good is no longer swept away when no player is near, as androids already weren't.
- Code: the troopers' and androids' shared MCA driving is one class, `FutureFolk`; `FutureAndroids.outfit` uses `rigUp`.
- From an ultra review of the Future code (fighters & guns). Built; not played.
