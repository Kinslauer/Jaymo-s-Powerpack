# NPC fists at vanilla pace, both fists in pit strings
- **NPC fists**: a bare-handed NPC's ordinary punch now comes at about vanilla pace (2-tick wind-up, 2-tick rest, about 5 ticks start to start), slower with a sparring trainer's lesson pace. Per Andy's pick these quick punches show no guard line or glint: you hold your guard rather than read each one (the guard-timing record still gets them). Red (unblockable) punches keep their tells.
- **Pit bouts** go at vanilla pace too: the two fighters trade a blow every 5 ticks (each his own every 10, they take turns), and each punch winds up in 2 ticks instead of 5 (`FightPit.EXCHANGE_TICKS` 16 to 10, `PIT_WINDUP` 5 to 2). Bouts have the same number of exchanges, so they end sooner.
- **Pit boxers' strings** alternate hands: Arrow Slit jab, cross, lead hook, uppercut; Long Guard jab, cross, jab, straight; Bastion jab/cross with its elbow and spinning backfist.
- Classes: `MobCombat` (FIST_UPSWING, FIST_REST, Swing.rest/fist), `FightPit.stringPunch`.
- Built; not played.
