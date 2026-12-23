# towns answer a player's blasts: crime, disaster, rebuilt seats, fear
- **A crime** (Andy's destruction picks, 2026-12-23): a player's blast that wrecks a realm's buildings (a meteor, a power,
  TNT they set off) is now Wrecking the Town, weighed by how much broke (light, middling, heavy), cried out by anyone who
  saw it, and found out anyway when 200 blocks or more go. Not a crime against a realm at war with yours, or your own.
  Siege engines stay the wall-breaking crime (`Strikes`, `Theft.Crime.WRECKING`).
- **Who did it**: folk who had you in sight while the rock was coming down, or saw it come from you, tie it to you; the
  talk of the meteor then names you ("That crater 40 blocks north of here? Aldric did that.") (`Oddities`).
- **Guards come**: a blast now draws the guard to look, like a gunshot (`BlastFright` through `Uproar.loud`).
- **A disaster**: a strike of 200 blocks, 3 dead, or 60 blocks out of the castle seat is a great strike: the news goes out,
  the treasury pays, the ruler answers by temper, relief quests appear, and the town remembers it for years, naming you if
  it knows (`DisasterRelief.strike`, `DisasterMemory`).
- **The bill**: the town pays for its mending, then sets the cost on whoever it blames as a bounty (`Bounties.bill`).
- **Castle seats rebuilt**: a seat is written down block by block once its chunks are loaded (`SeatPlans`, files in
  `jaymoskingdoms_seats/`); what a strike broke of it goes to the realm's builders to lay back, like a siege breach
  (`CityMending.seat`).
- **Court moves**: if the seat has no room left to hold court, court moves to the best room left in another of the realm's
  buildings, or to a vassal's keep, and comes home once the builders are done.
- **Fear**: a new reason to leave, building for a few days after a great strike, stronger for those whose own home was
  hit, fading as the town is mended ("Not staying where the sky falls on us") (`Emigrants`).
- **Standing**: after a great strike your standing there drops hard, the timid run from you on sight for a few days, and a
  ruler of a warlike temper may call it an act of war if you rule or serve a realm.
- Game tests: `StrikeTests` (weights, disaster marks, a seat's plan and what a blast took). Built; not played.
