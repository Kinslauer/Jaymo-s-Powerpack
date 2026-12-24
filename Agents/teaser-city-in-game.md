---
status: in-review
task: The Reason teaser in the game, part 2 (Kingdoms), the city half
branch: claude/project-thread-hgxy4z
with: 
pr: 4053
mods: Kingdoms, Kitchen
versions: 
started: 2026-12-23
owns:
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/TeaserCity.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/CityDawn.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/CityHall.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/CityFest.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/CitySeasons.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/CityCrown.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/CityRoost.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/CityFolk.java
  - kingdoms/src/main/java/com/jaymoskingdoms/FilmCity.java
---
# The Reason teaser in the game, part 2: Kingdoms, the city half

**Task:** after part 1 (PR 4035, merged), the teaser's Kingdoms part in two halves. This is the first: five shots in a
real capital (dawn and court, festival, four seasons, stolen crown, dragon), 44 s, by command only.

## Notes
- Andy's picks: Decisions.md 2026-12-23 ("The teaser in the game: Kingdoms", every suggestion taken).
- Change notes: changes/kingdoms/teaser-city.md, changes/kitchen/film-year.md.
- Kingdoms reaches Kitchen's `SeasonTints.show(int)` by name, never by import.

## Done
- `/kingdom film teaser_city` and `/kingdom film place teaser_city`. Played in a dev game in the cloud in one capital
  (Bramreach: a walled farm town, an ATi sandstone castle 114 blocks outside its wall, the throne at the head of a
  banquet table), in low-end mode, and skipped in the middle of winter.
- Fixed on the way: Notus's and Boreas's sit, crash and glide clips were one frame long, which GeckoLib steps over on
  a screen under 20 frames a second (the dragon stood in its modelling pose, wings spread). They are 2 s long now.
- Not built yet: the one command for the whole teaser (Andy's pick); planned with the water half.
- Not tested: shader packs, a real graphics card, sound by ear, a second player, the full pack, a capital with no
  wall, a castle inside its wall, a hall with an aisle, a keep with no flat roof, without Kitchen.
- Seen, not changed: in the test game `/season set` turned leaves but not grass; the court wizard's ward ring shows
  in the festival's night sky.
