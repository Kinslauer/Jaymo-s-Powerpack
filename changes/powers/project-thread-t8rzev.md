# The future's rooftops: crews and camps up top, deadly streets, flashlights with beams and batteries
- **Holdouts now show up.** Moss carpets on the street counted as walls, so nearly every holdout's camp check failed,
  and a failure was remembered for good. Thin cover (carpets, snow layers) is walked over now, and every square that
  was passed over is looked at again (`FutureHoldouts.NONE_FIT` has a new id; the old one stays registered).
- **Rooftop camps** (`FutureRoofs`, Andy's picks): about one per 128-block square, on the nearest flat roof 7+ high.
  Three crews of survivors (holdouts, militia, raiders) and Frostborn trooper outposts. Each camp: fire, sandbag and
  scrap edge, crew-coloured tarps over beds, a lookout on a crate, rain catchers, planters, stores, a radio, the crew's
  banner, a rope pulley, a signal fire lit at night, a notice board lectern, Butterfingers turrets, plank/rope/ladder
  bridges to the roofs round it, a ladder up that stops 4 above the street, the ground floor barricaded, the top floor
  lived in, a stash under a moss carpet, and painted warning signs on the street walls. 15% are found already overrun
  (burnt tarps, skulls, the dead still up there, the last entries on the board). Old holdouts get a roof camp too.
- **Crews** (`FutureCrews`): trust per crew (the holdouts keep the old survivor trust), killing a crew's enemies where
  they see it earns with them, joining at 36 trust gives the crew's armband (placeholder icon: dyed rabbit hide, an art
  agent should draw one), and its enemies treat you as theirs while you carry it. Raiders fight the holdouts and militia,
  troopers fight everyone, holdouts and militia leave each other be.
- **Raids** (`FutureRaids`): about once a day within 150 blocks of a player (twice as often on a blood moon) a crew
  crosses a bridge to a camp it raids, with a flare and shouts; defenders may cut the bridge; the camp holds or changes
  hands. A camp with nobody left goes to the dead (if they're up there) or stands empty; cleared, the crew you stand best
  with moves in half a day later.
- **Camp life** (`FutureCampLife`): leaders give jobs (clear the nearest hive, fetch, hold off a coming raid, escort one
  of theirs to a friendly camp) paid in trust and kit; the board shows the rooftops' news nearest first; radios relay
  other camps' whereabouts, news or static.
- **Deadly streets** (`FutureStreets`): packs of 3-6 dead come up streets out of sight (cap 16 by day, 26 at night,
  40 on a blood moon, within 64 blocks); pack dead with no player near go. On a blood moon, the dead packed 5 deep at a
  wall under someone they want climb it.
- **Flashlights** (`FutureFlashlights`, `client/power/chrono/FlashlightBeams`): a visible shaft and a pool of light
  where it lands, up to 30 blocks, for everyone holding a lit one; off hand under a gun rides the gun. Batteries are
  Butterfingers' jacket cells: a charge lasts 10 minutes lit, shown as the item's bar; sneak + use puts a cell in.
  Survivors and troopers switch theirs on at night and in dark rooms. Per frame: one block ray per beam (16 at most
  within 64 blocks), 24 small quads each; low-end mode draws only the pool. Per tick: nothing new every tick; the camp,
  street, raid and job checks run with the hordes' 2-second check per player.
- Troopers with a home (an outpost's) keep to it (`FutureFolk`).
- Classes: `FutureCrews`, `FutureRoofs`, `FutureRaids`, `FutureStreets`, `FutureCampLife`, `FutureItems` (new);
  `FutureHoldouts`, `FutureSurvivors`, `FutureSurvivorMachines`, `FutureTroopers`, `FutureFolk`, `FutureHives`,
  `FutureMachines`, `FutureFlashlights`, `Future`; client `FlashlightBeams` (new), `ChronoPowerClient`.
- Built; not played.
