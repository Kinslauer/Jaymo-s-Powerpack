# Distant Horizons back, client-only
- **Distant Horizons 3.3.4** (LGPL-3.0, shipped unchanged by id) is in the pack again for players: far terrain drawn as
  simplified chunks past the render distance, through Iris and Complementary Unbound. It stays off the Deck server and
  Serverfiles (`notOnServer`), where its server side once hung a new world beside Chunky, and is marked client-only in
  the testers' packwiz pack. On the friends' server it keeps far terrain of land players have already seen; in single
  player it builds its own. Build Modpack no longer moves it out of the CurseForge profile.
- **Low-end mode** (`/lowend`) now also turns Distant Horizons' drawing off while it's on, and gives the player's own
  setting back when it goes off (`client/LowEndMode`, through DH's API by name).
- Built; not played. Frame rates, memory and the pack's own fogs (sea fog, dark moons, calamities) over far terrain are
  untested.
