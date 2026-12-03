# Checks around players no longer wait on land still being made
- **Server freezes**: after a life story set Manigraphic78 down in fresh land (2026-12-03 07:46), the Deck server ran
  slow for over a minute and its watchdog stopped it. Checks that run around every player each second (campfires
  keeping monsters off, noticing tripwires and levers) and several rarer ones read the neighbouring land while it was
  still being made, and each read waited for it on the server thread. They now skip land that isn't made and loaded
  and look again a moment later. Also the campfire check behind the 2026-12-02 23:19 crash.
- Guarded (Loaded.made in place of isLoaded, which in 26.3 is also true of land only scheduled): CampfireWard,
  Notice (tripwires and levers), LairLand (scum, withering), BurningBeast, Cordon patrols, AwakenedStrangers,
  WildStormElemental, CorpseEaters, ForestRangers, WildYear (scrub, flocks, bear dens), TaleCast (visits, way home,
  parcels), OliveLands groves, Seats archers' posts, Heavens (sky towers: only seekers near home look for theirs),
  StolenCrowns searches, PowderMagazine.
- Built; not played.
