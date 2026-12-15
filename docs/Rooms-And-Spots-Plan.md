# Rooms and spots plan (5x5 buildings with interiors people use)

Draft for Dege, 2026-12-13. No code yet. Questions at the end, each with a recommended answer.

## 1. The problem, where it fits, what we have

**The ask (Dege, 2026-12-13):** "use the technique for generating new kingdom structures that include interiors that our
NPCs can use realistically? i never see cooks, or butchers, or court with jesters, can i designate spots for this in each
asset? too often i see groups on the roof of a building when they could be filling the entire city's various interiors.
the buildings serve more cosmetic than function right now."

The technique is the 5x5 building method from the video Dege linked (YouTube was blocked from the cloud, so this is from
the transcript Dege pasted): split the footprint into 5x5 cells (a marker block every 4 blocks, 3 blocks between), put
up the log pillars and outlines first, then walls, fences, roof; stack and join 5x5 cubes for bigger buildings; detail one
cell at a time; extend later by adding cells on the same grid.

**Who it's for:** anyone walking a Kingdoms town or city (villages, fiefdoms, kingdom seats), all game stages.

**Lore placement (new):** the realm's masons build on a "four-pace grid" (every post four paces from the next), so any
house can take another room later; a house is read by its rooms, and a town by who is at work in them. Not appended to
`Lore.md`: the live vault is on Dege's PC and this thread has no folder on it. Needs a home in the lore from Dege.

### What already exists (keep all of it)

| What | Where | What it does |
|---|---|---|
| Daily plans and routines | `DayPlans`, `Routines` (1673 lines) | Each townsperson's day: work hours, meals, errands, evening |
| Cooks | `Kitchens`, `WorkScenes#cook`, `HearthWork`, `Meals` | Cook at a town stove, at an eatery, at Hearthstead furniture |
| Butchers | `TownTrades` (line 25: "every settlement keeps a butcher and a healer"), `JobHalls#butcherShop` | Town keeps a butcher; a butcher's building exists |
| Court and jester | `CourtLife`, `Courts`, `HallWatch`, `Seats#keep` (throne placed in the keep) | Courtiers stand by while court sits; a jester capers |
| Interior repair | `Interiors` | Fixes generated towns' job blocks, swaps ornaments, furnishes homes |
| Room finding | `Seats#room`, `TownFitting`, `Homemaking`, `Surroundings` | Walkable floor from a door, roofed and walled checks, villager scans |
| Seats | `Cushions`, `GroundSeats` | Stools in finished buildings get cushions |
| Code-drawn buildings | `Buildings` (2021 lines), `JobHalls`, `CivicHalls`, `Blueprint`, `Planner` | Every town building, drawn from the faction's `Palette` |
| Template marks | `WrittenStarts.java:254-272` | Reads DATA structure blocks in a `.nbt` (`spawn`, `place:<name>`, `gate:<name>`), then removes them |
| Library of templates | `Library`, `CtovHalls`, `DntBuildings` | Other mods' and shipped `.nbt` buildings that builders can raise |

So cooks, butchers and jesters are already written. They're rare or invisible for the reasons in the next part.

### Why groups end up on roofs (found in the code, not seen in a game)

1. **Chimney fires count as town campfires.** `Buildings#chimney` (line 1043) and `Buildings#house` (line 358) top
   chimneys with a lit `CAMPFIRE`. `Routines#landmarks` (line 1647) finds fires by the top block of each column
   (`MOTION_BLOCKING_NO_LEAVES`), so a chimney top is a "fire". In the evening, `FIRE` is listed twice plus `DANCE`
   (line 534), so about 3 in 10 evening picks walk to a fire, and on many towns that fire is on a roof.
   `TownFiresides#nearestFire` (line 81) takes the lit campfire nearest the bell within 32 across and 8 up, with no check
   that it's on the ground, so the evening campfire gathering (`EveningRoutines`, up to 6 sitters) can also be a chimney.
2. **Strolls aim at the top of whatever is there.** `Routines` `STROLL` (line 589) picks a point round the bell and takes
   the heightmap top, which is a roof when the point falls on a building.
3. **"Somewhere to stand" falls back to the roof.** `Construction#standable` (line 1310) returns the heightmap top when
   nothing within its radius fits.
4. Once up, `Stranded` helps them down only after a path fails, so a group that reached its "fire" just stays.

### Why there are no jesters, few visible cooks and butchers

- **Jesters** need a `WEALTHY` kingdom (`CourtLife.java:46`), which is a worth of 1000 (`Wealth.java:24`: treasury +
  4 per villager + 60 per fiefdom). A kingdom of 60 people and 3 fiefs is 420 plus its treasury, so most never get one.
  Court also only sits while the ruler is by the throne.
- **Cooks** in a realm with an eatery cook there only (`Kitchens#cook` returns early, line 47), and an eatery from another
  mod often has no stove they can reach. **Butchers** exist but work at a smoker, often in a building with no real room
  (the `Interiors` note: 26 Epic Structures trade buildings had no job block of their own trade).
- Nothing gives a building **places for people who aren't working**: inside a house there's a bed and a job block, so free
  time is spent outdoors (bell, strolls, fires).

## 2. The plan, by what players will notice first

**Step 1, the simplest first step (small PR): get people off roofs.**
- A fire is a gathering fire only if it stands on the town's ground: it has open, walkable floor beside it on at least 3
  sides and no room under it (`Seats#roofed` style check). Applied in `Routines#landmarks` and `TownFiresides#nearestFire`.
- Strolls and the `standable` fallback search down from the top for the first standable floor that a path from the street
  reaches, and skip a spot on top of a building.
- Check: unit test on a drawn house with a chimney (the fire is skipped); in game, `/kingdoms` dev view shows evening
  groups at ground fires.

**Step 2: spots in every building asset.** One format for both kinds of asset:
- **Template files (`.nbt`)**: a structure block in DATA mode with metadata `spot:<role>` or `spot:<role>:<facing>`
  (e.g. `spot:cook:north`), the same mark style `WrittenStarts` already reads. Read at placement, removed from the world,
  saved on the building.
- **Code-drawn buildings**: `Sketch.spot(x, y, z, role, facing)` beside `Sketch.set`, so every `Buildings`/`JobHalls`
  drawer can mark its own.
- **Buildings from other mods** (CTOV, Epic Structures, vanilla) can't be marked by hand, so a scan like `Interiors` adds
  spots from what's inside: a stove or smoker makes a `cook` spot in front of it, a throne a `ruler` spot, chairs and
  stools `seat` spots, a bar counter a `barkeep` spot.
- A per-faction **spot book** (positions, role, building, who holds it now, one person per spot). This is what fixes the
  clumping: people take a free spot instead of all walking to one point.
- An in-game way to mark spots on buildings you or a town already built (a spot stake held like the Surveyor's rod,
  picking a role from a wheel). Saved the same way.

**Step 3: people use the spots.** No new AI, only new places to send them:
- Work hours: `HearthWork`/`WorkScenes`/`Kitchens` look in the spot book first (`cook`, `butcher`, `baker`, `barkeep`,
  `smith`, `scribe`, `guard_post`) and fall back to today's block search.
- Meals and evenings: `DayPlans`/`Routines` add an indoor choice: a `seat`, `table` or `hearth` spot in their own home or
  the tavern. Rain already sends people indoors, now there's somewhere inside to be.
- Court: `CourtLife` places courtiers on `courtier` spots and the jester on `jester` spots instead of "near the throne".
- Check: game test places a marked building and asserts a cook takes the cook spot; Jade line shows "At the stove".

**Step 4: 5x5 generator for new buildings.** A `Modules` drawer that builds on the transcript's method:
- A building is a set of 5x5 cells on a grid (posts every 4 blocks, so neighbouring cells share a wall line), one or two
  storeys, each storey 5 tall counting the floor.
- Drawn in the video's order: log posts on the grid, wall outlines, walls (palette wall, windows, fences on a porch cell),
  roofs per cell stack (gable or hip from the cell's shape), then details per cell.
- Each **room module** (one or more joined cells: the shared wall is left out) has its furniture and its spots:
  kitchen (stove, counter, `cook` x1-2), butchery (block, hooks, `butcher`), taproom (bar, tables, `barkeep`, `seat` xN),
  bedroom, hall (`hearth`, `seat`), throne room (`ruler`, `courtier` x4-6, `jester` x1-2, `guard_post` x2), stair cell,
  porch cell.
- **Extensions**: a town's planner can add a cell to a standing module building (a back kitchen, another bedroom) instead
  of a new building, as the video's "add an extension on the side" step.
- Materials from the faction's `Palette`, so it fits every land.

**Step 5: first buildings from the generator** (recommended set): a tavern with a back kitchen (cook, barkeep, seats), a
butcher's shop with a smoke room behind (butcher, a customer spot at the counter), a great hall for kingdom seats (throne
room with courtier and jester spots), a townhouse (hearth, table, beds), a guardhouse. Each in 2-3 sizes from the cell
count. These go in the planner's growth lists beside today's buildings, not instead of them.

**Step 6: jesters for more courts.** Any kingdom whose seat has a throne room with `jester` spots keeps a jester at
`PROSPEROUS` (120) instead of `WEALTHY`, and also when a player holds court. (Dege's call, question 3.)

## 3. The sceptic

- **Assumption:** the roof groups are the fire and stroll causes above. I found them in code but haven't seen Dege's
  clips of it; a gathering at a bell under a roofed market (`TakeCover`) or a tower `Castle` archer post could also look
  like it. A clip or the coordinates of one town would confirm.
- **Assumption:** Dege's cities are mostly our drawn buildings. If they're mostly Epic Structures / CTOV towns (taken as
  seats by `Seats`), the generator in step 4 only helps as towns grow; step 2's scan matters more.
- **Clash:** `Kitchens#cook` deliberately sends cooks only to eateries in a realm that has one. Step 3 keeps that and adds
  the spot as the eatery's own stove, so it doesn't fight the rule.
- **Clash:** `Elbowroom` and `MakeWay` push crowds apart. One person per spot should make them fire less, not more.
- **Risk, lag:** the spot book is a list per faction, looked up when someone picks a step (no scanning per tick). The
  other-mod scan runs once per building, as `Interiors` does now.
- **Risk, too big:** steps 2 to 5 are one feature but too big for one PR. Suggested PRs: (A) step 1; (B) spot book +
  marks + use in work and court (steps 2-3); (C) generator + tavern and butcher (4-5a); (D) great hall, townhouse,
  guardhouse, jester change (5b-6).
- **Missed opportunity:** `Library` already holds 210 pattern books; once marks exist, the shipped `.nbt` buildings can be
  marked in a structure-block session by Dege (or by script from their furniture).

## 4. Choices

**How spots are marked in templates.** Options: (a) DATA structure blocks in the `.nbt` (`spot:cook:north`); (b) a JSON
file next to each template listing positions; (c) a placeable "spot" block saved in the template.
Factors: can Dege mark one in the game's own editor, survives rotation, no leftovers in the world, works with existing
tools. (a) is placed and edited in-game with a structure block, rotates with the template, is already read by
`WrittenStarts`, and is removed at placement. (b) breaks when a template is resaved. (c) needs a new block that could be
left in builds. **Recommend (a)**, plus `Sketch.spot` for code buildings.

**Cell size.** The video's 5x5 counts the posts (3 blocks of wall between posts, a 3x3 room per cell). That's small for a
kitchen alone, so rooms are usually 2 cells (3x7 inside) or 2x2 (7x7 inside, the shared posts removed or kept as a
column). **Recommend** the video's grid as is, with rooms made of joined cells.

## 5. Check of this draft

- **Confirmed** (read in the repo): the files and lines named above; mark style at `WrittenStarts.java:254-272`;
  `CourtLife.java:46` wealthy gate and `Wealth.java:24` thresholds; chimney campfires at `Buildings.java:358` and
  `:1043`; fire scan at `Routines.java:1647-1660` and `TownFiresides.java:81-111`; stroll target at `Routines.java:589`;
  `Construction.java:1310` fallback.
- **Inferred:** that `Courses#aim` lets people walk up onto roofs that have stairs (not read). That the cloud's YouTube
  block didn't change the method (the transcript was used).
- **Not checked:** no game run; Dege's clips of roof groups not looked at in this thread; the live vault (`Lore.md`,
  `Decisions.md`) is on Dege's PC; Epic Structures / CTOV templates not opened.

## Questions for Dege

1. **Start with the roof fix as its own small PR now?** Recommended: yes, it's quick and independent.
2. **Spot format:** DATA structure blocks `spot:<role>[:facing]` in templates, `Sketch.spot` in code, auto-spots for other
   mods' buildings. Recommended: yes, all three.
3. **Jesters:** any prosperous kingdom with a throne room keeps one (recommended), or keep "wealthy only" and lower 1000?
4. **First generated buildings:** tavern with kitchen, butcher's shop, great hall, townhouse, guardhouse (recommended),
   or another set?
5. **Roles for the first pass:** cook, butcher, baker, barkeep, smith, scribe, guard post, ruler, courtier, jester,
   seat, table, hearth. Anything missing (servants, musicians/bards, maids, a priest at a pulpit)?
6. **New buildings replace or join today's?** Recommended: join the planner lists beside today's buildings, so towns
   mix both.

## Dege's answers (2026-12-13)

1. Yes: the roof fix goes first as its own PR. (`Construction#standable`'s heightmap fallback was left alone: builders
   use it too and may need to stand on a roof they're building.)
2. Yes, all three spot sources.
3. Jesters stay wealthy-only: "they gotta flaunt it somehow. makes the have nots mad".
4. The recommended first set (tavern with kitchen, butcher's shop, great hall, townhouse, guardhouse).
5. Add priests and bards: "some of the named companions are priests and bards so they definetly need to be working"
   (roles `priest` at a pulpit or altar, `bard` on a tavern or hall stage).
6. Mix both.

## Status

- PR 3343 (merged): step 1, the roof fix (`Grounded`).
- PR 3347 (merged): steps 2 and 3, spots (`Spots`, `SpotLife`, `Blueprint.Spot`, `Sketch.spot`).
- PR 3352 (merged): steps 4 and 5a, the 5x5 generator (`Modules`) with the tavern and the butcher's house.
- PR 3358 (merged): the great hall (a wealthy kingdom's; `CourtLife` holds an evening feast there on its marked courtier and
  jester spots), the townhouse (one house in three) and the guardhouse (half the barracks).
- Choice made: the great hall does not move the realm's keep or throne. The throne is used in about 60 places (sieges,
  ruins, guard posts, the panic room), so day court stays at the throne and the hall is for the evening feast.
- This PR: step 4's extensions (`Wings`). The planner adds a wing of one or two rooms against a side or the back of a
  standing 5x5 house, tavern, butcher's or guardhouse (never its front), drawn in the host's kit under a flat roof, and
  knocks a doorway through the host's wall when it's done. It's tried when a town has nothing new to build or nowhere to
  put it, and one fresh plan in three that would put up a new house or other 5x5 kind first. At most two wings a building.
  Operators can start one with `/... project start wing`. The great hall gets none: it's one tall storey, and a wing's
  roof wouldn't meet its wall.
