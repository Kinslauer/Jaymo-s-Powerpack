# Immersive Pillagers places: his camp and three labs held by our illagers, buried remains, gyrodyne raiders, squad horns and drums

- Andy's Immersive Pillagers picks (2026-12-23), part 2. Conczin's Immersive Pillagers (GPL-3.0, his permission to port),
  credited in `licenses/immersive-pillagers/NOTICE`.
- "His places" (p4): his raider camp (plains, meadows, light forests), raider lab (dark forest, old taigas), desert lab
  and snow lab now stand in the world as illager sites. His blocks are kept; his mobs are swapped for posts of our own
  illagers (a camp keeps a captive), held like the other illager sites by world tier, and his loot for ours. The labs'
  iron-bound caches are Reinforced Chests with the lab's loot, locked: a rusty key or a lockpick at the same level.
  His buried remains (five, and a desert one) lie under plains, meadows and deserts: a dig site with bones, a little
  of the old illagers' things, now and then a rusty key or evoker's notes. (`IllagerSites`, `RaiderSitePosts`,
  `tools/immersive_pillagers_sites.py`)
- "Gyrodyne raiders" (p5): with Immersive Aircraft in the pack, about one illager hit squad in four comes with a gyrodyne
  or two overhead, two pillagers to each: one flies, one shoots. One in three carries a rotary cannon on its turret,
  the rest a heavy crossbow on the nose. They make runs at the player the squad came for and at whoever shoots at
  them; a town's flyers go for them. Kill the pilot and it falls; climb in and it's yours. (`AircraftFlights`,
  `SquadMounts`)
- "Horns and drums" (p6, our own version and sounds): about half the hit squads come loud. One pillager slings a drum
  and beats it with two bones as they march, quicker once they're on you; struck or crowded he takes his crossbow up.
  Their leader blows a horn as the squad first comes into your sight and the charge as it closes. The horn calls are
  new and our own (`tools/gen_squad_horn.py`); the drum is the camps' drum. (`SquadCalls`, client `WaistDrum`)
- Built; not played.
