# Looking for job sites, bells and beds no longer reads unloaded land off disk
- **Server freezes**: villagers without a trade looked for a free job site 96 blocks round them every few seconds. For
  land that wasn't loaded the game read its job sites off disk and waited for them on the server thread; with the land
  round a newly spawned player being made, that waited past the watchdog and crashed the Deck (2026-12-03 22:30). They
  now look in each of the settlement's own buildings (the only places that count) whose land is loaded, nearest first.
- The same for other searches for job sites, bells, beds, lanterns, churches and portals in the background: camps,
  Blossom villages, steam towns, village styles, Epic towns, horde wards, storm horns, high ground, portal raids, homes
  and home-making, town work beds, sextons, shy deer, ruins, the Speakeasy, kits' kindling, people moving apart,
  Blossom wards and kingdom founding. Each looks only in loaded land (a bell or bed in land not loaded is missed until
  it loads) or waits until the land round it is loaded.
- New `Loaded.poiReady` (the square of chunks a PoiManager search reads: floorDiv(radius, 16) + 1 chunks each way).
- Built; not played.
