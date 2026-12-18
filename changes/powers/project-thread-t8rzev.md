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
- **Future wakeups** (`FutureWakeups`, Andy's picks): left for dead or knocked out cold in the future with no other
  player within 64 blocks, someone pulls you off the street (a new `Mortality.WAKEUPS` hook, asked before captors, cells
  and villages; `Mortality.Taken` can carry what happens once you're laid down). A trooper who downed you takes you to
  its lab, a raider digs you out; otherwise it's a roll of what has a camp loaded within 260 blocks, leaning to the crew
  camped nearest: an Omen carries you in its spare seat through a pack of the dead to a holdout camp (30-60 s awake,
  you can shoot), its pilot stays there and the holdouts start at 18 trust; the militia take you in with a rifle, three
  mags' rounds and 18 trust (raiders -4); the Frostborn lab straps you down on an outpost roof with your gear in two
  barrels and a lasting change (a grafted Hail Rig piece bound to you, cold-proof skin, or a scar: 1 heart less and a
  10% limp), 12 heaves to get free, then the alarm and a hunt till you're 100 blocks clear (Frostborn-blooded players
  roll half and half into a cadet's wake instead: a whole Hail Rig, troopers don't shoot them on sight and give them
  work, the other crews start at -6); the raiders keep a quarter of your things in their stores and want batteries,
  iron or bread in 2 days, or they mark you and send a party; a stalled sweeper truck (built of blocks: the trucks had
  no model in the game) with your wounds dressed and a Worky that asks if you're okay, follows you a minute and chimes
  the way to the nearest camp. Cold-proofing: `Freezing.immune`, `Feathers`' cold, and `FutureColdProofMixin` on
  `LivingEntity.canFreeze`. Client `StrapStruggle` sends the heaves. Per tick: a loop over players for the straps (an
  attachment check each), the Omen ride only while one is riding; marks and debts every 5 s.
- Built; not played.
