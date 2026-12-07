# Road builders: Country Roads plans, the realms build

Draft, 2026-12-06, for Andy to pick from. No code yet. Written with the `draft-addition` and `new-gameplay` skills.

## Andy's picks (2026-12-06)

Picked on the pick page and recorded in Decisions.md. These overrule the recommendations further down where they differ.

| # | Question | Andy's pick | Same as recommended? |
|---|----------|-------------|----------------------|
| 1 | Unclaimed villages (D2) | A road is built once any Kingdoms faction holds either end. Never between unvisited villages. Worn tracks held back for later | Yes |
| 2 | Roadless start (D3) | New worlds start roadless, except **kingdoms only** (Epic towns, old realms) get a one-off head start | **No** (I'd recommended a short free stretch for every new town) |
| 3 | Unloaded land (D4) | Progress is paid by the clock, chunks inside the paid stretch are paved as they load, and the road gang is only seen near players | Yes |
| 4 | Cost and pace (D5) | Stone as priced, plus crew time (~100 blocks a crew-day), at most half a day's stone per road, desert sandstone counted as free sand | Yes |
| 5 | King's Roads too (D6) | Yes, one rule for every road | Yes |
| 6 | Moog's Paths villages (D7) | **Crew-built too** (Andy answered "yes" to "does do it mean that?") | **No** (I'd recommended leaving them) |
| 7 | Bridges and tunnels (D1) | Plank decks and over-the-ridge roads first, then bridges and tunnels as their own dearer jobs, painted by Country Roads' own painter | Yes |
| 8 | Lore | "Who keeps the roads" approved | Yes |

What the picks change:
- **Step 1** stays as written: the plan-only switch, with Country Roads routes paved free by `Roads.java` as their chunks load.
- **Step 2** also takes in pick 5. Kingdoms' own King's Roads (`country=false`) get the same frontier and bill, so step 6 merges into step 2.
- **Pick 2:** a kingdom founded on a new world gets a one-off head start on its links. Fiefs and villages start at their gate. How far the head start reaches isn't settled; I'd suggest the first ~128 blocks of each link, as in D3 b.
- **Step 5 (worn tracks)** stays held back.

### Step 1, as built (branch `claude/road-plan-only`)

Found by decompiling Country Roads (beta.9), which settles the step 1 unknowns below:
- `GenContext.skipRoads()` is what Country Roads checks before reading road masks (`begin`), before holding a chunk step
  (`ChunkGateMixin`), before storing empty road columns, and before adding a wayside camp (`ChunkStatusTasksStartsMixin`).
  **`GenContextPlanOnlyMixin`** makes it answer true, so no masks are read and nothing is painted or held.
- `ChunkLoadGateMixin` asks `RoadGate.camp` without `skipRoads`, and that wait plans the region first.
  **`RoadGatePlanOnlyMixin`** answers it with "no wait" and drops `RoadGate.urgent` (re-ranking plans round a chunk
  the server waits on).
- `Retrofit.onLoad` paints any loaded chunk with no `RoadColumns` recorded when `roadsInOldChunks` is on, and a
  plan-only chunk records none. **`RetrofitPlanOnlyMixin`** stops it.
- **`RoadNetworkPrefetchMixin`** stops planning ahead of players. A road is planned when `CountryRoadsLink` asks for it.
- `RoadColumns.isRoad(level, x, z)` says whether Country Roads painted a column. **`CountryRoadsLink.painted`** uses it,
  so `Roads.pave` leaves a stretch Country Roads painted before (in worlds older than this change) as it is, lamps
  included.
- `RoadPool.PLAN_ONLY` (on when Country Roads is loaded) switches all of this.
  `-Djaymoskingdoms.countryRoadsPaint=true` brings Country Roads' painting back.
- Still unknown: whether Country Roads' village streets (`StreetPainter`) paint without masks. They're painted inside
  `RoadPainter.paint`, which plan-only skips, so village streets are most likely gone in new land. A play test will
  show it.
- **Moog's Paths villages** (pick 6): `RoadPool.MOOGS_VILLAGES_BUILT` makes `PathsRoadPoolMixin` answer "no road" for
  every village network (`village_road_*`), so Moog's Paths lays no village road as the world generates or loads. A
  village's roads are its King's Roads, planned by Kingdoms' own A* (Moog's Paths has no route to reuse). Its
  non-village roads and wild trails stay. Already-laid chunks keep their road.
  `-Djaymoskingdoms.moogsVillageRoads=true` gives them back.
- Known gap: chunks of a `country` King's Road that were already marked laid (milestones only) before this change
  aren't paved again, since re-paving would place a second milestone and scene.

## 1. The problem, the place, the plan

### What Andy wants
Andy (2026-12-06): instead of Country Roads painting its roads into the world while chunks generate, **its planned
roads go onto a realm's builders' list, and the builder crews build them over time as they gain materials.**

Why now: the Deck server froze twice on 2026-12-06, at 5:19 PM and 5:52 PM. Country Roads holds every chunk-generation
thread (`RoadGate.awaitOrRelease`) until the roads near a chunk are planned, and on the Deck road planning can take
minutes. Two PRs ease this without changing gameplay, and both are now merged:
[#2860](https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2860) lets held workers go whenever the server tick is more
than 2 s late, and [#2862](https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2862) answers Country Roads' big
village searches from 512-block tiles found once. Andy's idea goes further: it takes Country Roads off the
chunk-generation path altogether, so nothing ever waits on a road plan again.

### Who it's for
Every player in the Overworld, from the first day. It's felt most:
- **Early (Hearth):** the roads you can see near the first village are the ones its crew has built.
- **Realm players (lords, kings):** a road becomes something your town spends stone on, and you can watch it grow.
- **Travellers and the Wayfarer:** the road network is denser near busy realms and thins out towards the Borderlands.

### Where it lives in the lore
It fits the world tiers in `Lore.md`, "The shape of the world":
> **Borderlands**: past the last milestone the roads stop being kept, and what lives out there had to grow hardier.

A road that a town's crew builds and keeps is exactly a "kept" road. It also fits "The masons' pattern books" (a realm's
builders work in their land's own wood and stone) and "Wayside inns" ("Where a King's Road runs long between two
towns..."). `WaysideInns` already waits until "the road is paved there" before it raises an inn, so an inn going up
halfway along a road that has just been finished is good feedback for free.

Placement paragraph (appended to `Lore.md`, marked `(new)`, for Andy to approve):

> **Who keeps the roads** (new) (Claude's placement for Andy's road-builders idea, 2026-12-06, for Andy to approve;
> beside "The shape of the world"). The ways between the old villages were walked and staked long before any crown:
> every elder knows which valley the road to the next town ought to take. But a way is not a road until somebody builds
> it. A town's builders lay its roads out from their own gate, a stretch at a time, as the storehouse can spare the
> stone and timber. They grade the ground, fell what's in the way, plank the fords and hang a lantern where the dark
> comes early. A rich realm's roads are paved stone a day's ride out. A poor village's are a dirt track as far as the
> first hill. Where no town keeps a road, the way is still there, but only on the elders' word. That is what "past the
> last milestone" means.

### What we have to build with (read, not assumed)

**Country Roads** (jar `country-roads-1777943-9876420.jar`, `1.0.0-beta.9+26.3-fabric`, "LicenseRef-All-Rights-Reserved",
by Profet; compiled against in `kingdoms/build.gradle:97-100`, never required):
- `plan.RoadNetwork`: `get(level)`, `edgesNear(...)`, `plan(Edge)` returns `CompletableFuture<EdgePlan>`, `plansReady`,
  `mask`/`maskNow` (a chunk's road mask), `streets(x, z)`, `prefetch(...)`, `readyPlans()`. It plans on its own threads.
- `plan.EdgePlan`: per route point `x[]`, `z[]`, `y[]`, half width `hw[]`, and **`kind[]`: GROUND, CAUSEWAY, BRIDGE,
  BOARDWALK, TUNNEL**. Bridges are `TIMBER` or `STONE` (`bridge[]`, `bridgeWood[]`, `bridgeRise[]`). There are also
  `decor` (SIGN, LAMP, ORCHARD, PROP), edge banks (`earth[]`: STONE_WALL, FENCE, HEDGE), `fields` (wheat fields), the
  road's end names `nameA`/`nameB`, and a wayside camp (`campChunk`, `camp`, `campBoxes`).
- Generation hooks (its own mixins): `ChunkStatusTasksMixin` (`countryroads$begin`, `countryroads$paint`),
  `ChunkStatusTasksStartsMixin` (`countryroads$camp`, the wayside camps' structure starts), `ChunkGateMixin` and
  `ChunkLoadGateMixin` (the gate), and `ChunkWaitMixin` (it hears the server waiting).
- `plan.RoadGate`: `awaitOrRelease`, `campOptional`, `deferred`/`undefer`, and `ON` (true unless
  `-Dcountryroads.blockingWait=true`). `CAP_MS` comes from `-Dcountryroads.waitCapMs` (default 2000).
- `gen.GenContext.skipRoads()`: true on Distant Horizons threads or while stopping. It's the mod's own way to make a
  chunk without roads.
- `paint.RoadPainter.paint(Canvas, ChunkMask, RoadColumns)`: the live painter. **`retro.Retrofit` already uses it to
  paint roads into chunks that were made before the roads were planned** (`Config.roadsInOldChunks`, which is `true` in
  our instance's `config/countryroads.json`). It skips chunks that players have lived in (`LIVED_IN = 72000` ticks) and
  chunks with crafted blocks (`isCrafted`). It has a public `paused` flag (`-Dcountryroads.retrofit.paused`).
- `RoadPainter.NO_PAINT` comes from `-Dcountryroads.noPaint`. What exactly it skips: **unknown** (not decompiled).
- Its config (`newWorlds`): `villageStreets`, `signposts`, `waysideCamps`, `roadsideProps`, `wheatFields`. Elsewhere:
  `housePaths`, `noMonstersOnRoads`, `roadsOnMaps`, `playerSpeed`, `mountSpeed`.
- It has its own surveyor's stake (`path.StakeItem`, `path.HousePaths`, `path.Tunnels`, `path.BridgeKit`): a player
  stakes a door and the mod lays a path to the road, with tunnels and kit bridges.

**Kingdoms:**
- `Roads.java` (King's Roads). Planned every `PLAN_TICKS` (600), one road at a time, off the server thread. Links:
  `wanted()` joins each town to its `LINKS` (2) nearest within `LINK_RANGE` (700), a fiefdom to its overlord, every town
  to its capital within `CAPITAL_RANGE` (1600), and greenskin camps of a tribe. **Paved a chunk at a time as chunks
  load**: `CHUNK_LOAD` queues the chunk and `pave()` does at most `CHUNKS_PER_TICK` (2) a tick. Paving does three wide
  (`HALF` 1), grading of up to `GRADE` 3, half steps (`step`), tree felling (`fell`), plank bridges five wide with fence
  rails (`BRIDGE_HALF` 2; planks laid **on** the water surface), lantern posts every `LAMP_EVERY` 12 points (about 48
  blocks), milestones at both ends (`milestone`, with `SignpostCompat`) and staged scenes. It leaves `TOWN_CLEAR` (56)
  round a seat alone and paves in stone within `PAVED_NEAR` (120). **It's free today**: no crew, no materials.
- `Roads.Road(... boolean country)`: "the route is a Country Road already joining the two towns (`CountryRoadsLink`),
  so nothing is laid but milestones" (`Roads.java:127`, `678-681`).
- `CountryRoadsLink.route(level, from, to, step)`: finds the Country Roads `Edge` whose villages lie within `NEAR` (128)
  of the two towns, waits up to 60 s for `plan(edge)`, and samples `x/y/z` into a King's Road route. It doesn't read
  `kind[]`, so it never learns which points are bridges or tunnels.
- `RoadPool`: half of all village spots draw Country Roads and the rest keep Moog's Paths (`COUNTRY_SHARE` 50).
- Our Country Roads mixins (`mixin/countryroads/`): `GenContextMaskMixin` (the masks wait and let go),
  `RoadNetworkReadyMixin` with `CountryRoadsReady` ("planned yet?" never holds the asker), `VillageOracleRoadPoolMixin`,
  `RoadGradeMixin`, `RoadBankMixin`, the pebble mixins, and the One Dimension band mixins.
- `Builders`: a crew of a foreman and workers, `CREW_START` 3 up to `CREW_MAX` 6, looked for within `CREW_RANGE` (160)
  of the seat. `Builders.setBrain` gives them their brain, which is `Construction`.
- `Construction`: the foreman stakes a site, workers fetch raw materials from storage (`Storage.take`), carry them,
  ready the ground and lay blocks, and stop when materials run out or the faction isn't at peace (`Economy.atPeace`).
  `advance()` is the sleep catch-up (`CATCH_UP_TICKS_PER_BLOCK` 60, at most `CATCH_UP_MOST` 1500 a night), and it only
  works while the site is wholly loaded.
- `Works.Site(projects, built, plots, wall)`: the job list is `projects`, a list of `Works.Project(entry, origin, ...,
  stage, index, credit, ...)`. A project is a building at one origin.
- `Planner`: picks the next building while `Economy` is healthy, there are enough people and the town is at peace.
- `Materials`: what a block costs, in eighths of a raw item. Stone-sounding blocks (cobble, stone bricks, andesite,
  **sandstone**) cost 1 cobblestone. Wooden blocks cost ¼ log, a log costs 1, and fittings (lanterns) cost ¼ log.
  **Free**: soil, sand, dirt path, gravel, coarse dirt, snow and plants ("dug or gathered on site").
- `Production`: a day's materials are `min(192, (4 + 2×villagers + staff) × 2) × share`. The share is 100% for a kingdom,
  80% for a fiefdom and 60% for a village, then nudged by temper and focus, and split into logs and rock by the land's
  woodland share. So a 20-villager village makes about 52 items a day (about 26 rock on half-wooded land), and a big
  kingdom makes 192 (about 96 rock).
- `Villages.found`: every vanilla bell a player comes near becomes a `VILLAGE` faction with a storage shed and "a small
  builder crew in work clothes".
- `TownProjects`: the shared "bridge" town project (128 planks, 32 logs, 4 lanterns) gives a town more road links
  (`extraLinks`, `Roads.hurry`).
- `WaysideInns`: an inn halfway along a long King's Road, built out of sight, once the road is paved there.
- `Milestones`, `Journeys`, `Caravans`, `Roads.ahead`: travel follows a road's **route** (its points). Being paved
  isn't needed to follow it.

### The three rules for living things
This isn't an animal, plant or people's way of life, so they don't strictly apply. The idea meets the spirit of them
anyway. There's a **feedback loop**: a town's stone goes into its road, the road brings caravans, inns and travellers,
and they bring trade back. And **stewardship**: a lord who stocks the storehouse gets roads sooner, while nobody is
punished for leaving it be, because the old way still shows on the map and the elders still give directions.

### Obstacles
- **We can only mixin.** Country Roads is all rights reserved, so the pack ships the unchanged jar and we only mixin
  into it or call it (as `CountryRoadsLink` already does). No copying its painter, palette or bridge kit into our code.
- **Retrofit would undo "plan only".** With `roadsInOldChunks` on, `Retrofit.onLoad` paints roads into loaded chunks
  that don't have them. Turning off generation-time painting alone would just move the painting to chunk load. Retrofit
  has to be held as well (its `paused` flag, a mixin on `onLoad`, or the config).
- **Painting on the server thread costs ticks.** `Roads.pave` already does this (2 chunks a tick), but bridges and long
  stretches cost more. A crew that's catching up after an absence must spread the work out.
- **Unloaded land.** A crew can't stand in unloaded chunks, and `Construction.advance` only works on wholly loaded sites.
- **Planning still costs CPU.** It moves off the chunk-worker path but doesn't vanish. `RoadNetwork.prefetch` around
  players still plans, on Country Roads' own threads. #2862's tiles make the village searches cheap.
- **Other tracks' files.** `Roads.java`, `Construction.java` and `Works.java` are busy files, so check open PRs before
  touching them.

### Roadmap (ordered by what players notice most)

| # | Step | What it achieves | The check that proves it |
|---|------|------------------|--------------------------|
| **1 (simplest first step)** | **Plan-only switch.** Turn off Country Roads' painting, camps and Retrofit at generation and load. King's Roads that take a Country Road route (`Road.country`) are **paved by `Roads.java`** as they load, like any King's Road (free, as today). | No chunk worker ever waits on a road plan. Roads between visited towns still appear, at once, in Kingdoms' look. The freeze class is gone. | Build. On a test world: `RoadGate.gatedFeatures`/`gatedCamps` stay 0 (the `/countryroads` dev commands, if they print them, unknown); no Country Roads road appears in a fresh chunk; a King's Road with `country=true` gets paved; the Deck holds through a fly-out with no watchdog stop. |
| 2 | **Roads cost materials and crew time.** A road becomes a job on the nearer town's builders' list. A paid **frontier** (blocks along the route) moves out from the town as the crew pays for each stretch from storage. Chunks are paved only up to the frontier, as they load. | Roads grow out from towns over days. A rich realm's roads reach further. | A road's frontier saved in `Roads.Network`; paving stops at it; storage goes down by the bill; the ops-only `roads` command (`Roads.command`) shows the progress. |
| 3 | **The road gang is seen.** When a player is near the frontier, two or three of the crew are there, with a cart of stone, laying the next stretch for real (the way `Construction` lays a building). Away from players, the frontier moves by the clock. | You meet roadworks on the way. Road building is something you can find and watch. | Seen in game near a frontier; no crew is spawned where no player is within view distance. |
| 4 | **Bridges and tunnels as works of their own.** Read `EdgePlan.kind[]` in `CountryRoadsLink`. A BRIDGE or TUNNEL run becomes a separate, dearer job that the frontier waits on (see the table in section 3). | The big crossings are events: "the bridge at the river is going up". | A route with a BRIDGE run: the frontier stops at its bank until the bridge job is paid and built. |
| 5 | **Worn tracks** (only if Andy picks it, Q1). A free, ungraded, unbridged track (coarse dirt and path) laid on chunk load along Country Roads edges no town keeps. | Far land isn't wholly roadless. | A track is seen between two unvisited villages; no grading, no bridges, no lamps. |
| 6 | **King's Roads through the same pipeline** (if Andy picks it, Q5). Kingdoms' own A*-planned roads stop being free and instant too. | One rule for every road. | The same checks as step 2, on a road with `country=false`. |

Step 1 is playable on its own and is the one that fixes the freezes. Steps 2 and 3 are Andy's idea proper.

## 2. The sceptic

**Assumptions that might be wrong:**
- *"Country Roads only plans" can be switched cleanly.* We've seen the switches that exist (`skipRoads`, `NO_PAINT`,
  `waysideCamps`, `Retrofit.paused`, `RoadGate.ON`), but not decompiled what each one skips. `noMonstersOnRoads`,
  `roadsOnMaps` and the road speed perk (`perk.RoadSpeed`) may read the **painted** road columns, which a chunk keeps
  (`chunkmixin/*`: inferred from the names, unknown). If so, those perks go quiet on our roads, and Kingdoms' own
  `RoadPace` is what's left.
- *Village streets survive.* `villageStreets` (`StreetPainter`) paints a village's own streets. Whether it needs edge
  plans or the gate: **unknown**. If it's tied to the gate, villages lose their Country Roads streets too.
- *The roads players see today are Country Roads'.* Half the villages (`RoadPool`) use Moog's Paths, which also lays
  its roads as the world generates. This plan doesn't touch Moog's Paths, so those villages keep instant
  generation-time roads. New worlds would then be lopsided: Moog's villages have roads, Country Roads villages don't.
  (Question 6.)
- *"A realm's builders' list" is one list.* `Works.Site.projects` holds buildings at one origin each. A road is
  hundreds of blocks long and crosses other realms' land. It doesn't fit `Works.Project` without bending it, so it
  wants its own record (section 3).

**Clashes:**
- **`Roads.Road.country` means the opposite today.** "Country Roads laid this one; only the milestones below are ours"
  (`Roads.java:678`). Under this plan nobody would lay it. Step 1 must flip that meaning, or every Country route stays
  unpaved forever.
- **King's Roads are free and instant today** (`Roads.java`'s own doc: "paved a chunk at a time as its chunks load").
  If only Country Roads' routes cost materials, two towns joined by Kingdoms' A* get a free road at once while their
  neighbours wait weeks. That's the reason for Q5.
- **Decisions.md, 2026-11-24:** "King's Roads already lays settlement roads ... every town in a realm gets a road to
  its capital." Making roads cost materials doesn't break that ruling, but the capital road would then come last for a
  poor fief.
- **`Materials` prices sandstone as cobblestone.** A desert road (`Roads.surface` lays smooth or cut sandstone on sand)
  would be the dearest road in the game. That's odd, since sand is dug on site.
- **Andy's "thousands of gravel and cobble":** gravel is free in `Materials.free`. Only the stone is a real cost.

**Risks:**
- *Lag:* a crew catching up a long stretch at once when a player arrives. This needs the per-tick cap that `Roads.pave`
  already has.
- *A feature nobody finds:* if all the work happens off screen, players only ever see finished roads appear. Step 3
  is what makes it a feature.
- *Too big for one PR:* yes. Steps 1, 2, 3 and 4 are each a PR.
- *Griefing:* a player can strip a built road. `Roads` paves a chunk once ("what players do to it after is theirs"). Do
  crews mend roads? I'd say no in the first pass.
- *Starving towns:* a road job that takes all the stone stops the town growing. It needs a share rule (Q4).
- *Existing worlds:* chunks already painted keep their Country Roads roads. Only new land is plan-only. The Deck's
  current world would mix the two.

**Missed opportunities:**
- **Country Roads' own live painter.** `Retrofit` proves `RoadPainter.paint(Canvas, ChunkMask, RoadColumns)` works on a
  loaded chunk. Calling it ourselves when the frontier passes a chunk would give its full look (stone and timber bridges
  with spans, tunnels, causeways, boardwalks, hedges, signposts) without copying anything. That's the main alternative
  to Roads.java paving: decision D1.
- **`TownProjects`' "bridge" project** already exists as a thing towns club together for. A bridge job (step 4) could
  be that project, made real at a real river.
- **`WaysideInns`** waits for paving, so it'll follow the road gang on its own.
- **`StagedScenes.roadside`** could drop a roadworks scene (stakes, a cart, a fire) at a stalled frontier.

## 3. Keep what works

**Stays as it is:**
- `CountryRoadsLink` reading a Country Roads plan as a King's Road route (`CountryRoadsLink.java:51-79`).
- `RoadPool`'s 50/50 draw with Moog's Paths (`RoadPool.java:20`), so roads still don't overlap.
- `VillageOracleRoadPoolMixin`, `RoadGradeMixin`, `RoadBankMixin`, and the One Dimension band mixins: they shape the
  **plan**, which we still use.
- `CountryRoadsReady` and `GenContextMaskMixin`: dead while plan-only is on, but kept for the off switch.
- `Roads.pave` and `column`, `step`, `fell`, `lamp`, `milestone`, `ahead`, plus `Milestones`, `WaysideInns`,
  `Caravans` and `Journeys`, all following `Road.points`.
- `Builders` (the crews), `Materials` (pricing), `Storage.take`, and `Economy.atPeace` as the stop rule.

**What holds it back:**
- `Road.country` means "laid by Country Roads".
- `Roads.pave` has no frontier and no bill.
- `CountryRoadsLink` drops `kind[]`, the bridge type and decor.
- `Works.Project` is single-site.

**Focused changes, in order of impact:**
1. `mixin/countryroads/` gets a **`PlanOnlyMixin`** (new, beside the others). It makes Country Roads skip painting and
   camps at generation, and holds `Retrofit.onLoad`. The exact injection points come from decompiling
   `ChunkStatusTasksMixin`'s targets and `Retrofit.onLoad` during the build step. The candidates are
   `GenContext.skipRoads()` returning true, `RoadGate.awaitOrRelease` returning false without waiting,
   `RoadGate.campOptional` returning true, and `Retrofit.paused` set. The switch would be a Kingdoms setting, default
   on. `RoadPool` would get `PLAN_ONLY`, read once.
2. `Roads.java`: `country` stays in the codec (old saves). A new `boolean painted` (or a frontier, below) decides
   whether paving lays anything. In `pave(level, road, cx, cz, seats)`, the `columns.clear()` for country roads only
   applies to roads Country Roads really painted (worlds made before the switch).
3. `Roads.Road` gets a `frontier` (`int`, blocks along `Line.along` paid for from each end, or from the builder's end)
   and `builder` (the faction id). `pave()` only lays route segments where `along ≤ frontier`. A new `RoadWorks` class
   (new, beside `Roads`) holds the bill and the pace: once a day per faction (hung on `Production.day`, as `Production`
   does), it prices the next stretch with `Materials.cost` over the blocks `column()` would lay. It takes them with
   `Storage.take` and moves the frontier. It then queues the chunks now inside the frontier (`Roads.queue`).
4. `RoadWorks` takes its turn with `Planner` (Q4): a road job runs only when `Planner.ready` would let a building
   start, or every other job.
5. Step 3's road gang lives in `RoadWorks`: when a player is within view of the frontier and its chunk is loaded, it
   spawns up to three of the faction's builders there (`Builders.spawn(level, f, Folk.WORKER, at)`). They lay the next
   blocks by hand (the `column()` calls, a few a second) and go when the player does.
6. Step 4: `CountryRoadsLink.route` also returns each sample's `kind` (and bridge type). `Roads.Road` keeps a list of
   "works" runs (start/end index and kind). `RoadWorks` treats each run as a job with its own bill.

**Bridges, tunnels and camps: what Kingdoms' paving can and can't do**

| Country Roads piece (today) | `Roads.java` paving can? | What happens under this plan |
|---|---|---|
| GROUND road, graded | **Yes** (±3 grade, half steps, felling) | Paved by the crew. |
| CAUSEWAY (raised over wet ground) | **Partly**: fills up to 3 blocks with dirt | Paved as ground. Deeper marsh: it follows the ground. |
| BRIDGE, TIMBER or STONE, with spans and rise | **No.** Only a flat plank deck **on** the water, 5 wide, fence rails. No height, no arches, no stone, so boats can't pass under | Option A: plank deck (looks worse). Option B: a bridge job painted by Country Roads' own painter (D1). Option C: our own bridge designs (`Blueprint`) as a step 4 job. |
| BOARDWALK | **No** (only planks on water sources) | Same as bridges. |
| TUNNEL | **No.** `column()` reads the heightmap and only grades within 3, so on a tunnel run the road climbs over the ridge as it is, probably too steep | Option: a tunnel job (dig a 3×3 bore along `y[]`, frames every few blocks) built by our own code. Or reroute over the top (the plan's `y[]` already says where it wanted to go). |
| Lamps (decor LAMP) | **Yes**, our own lantern posts | Ours, every ~48 blocks, paid for (fences and a lantern ≈ ¾ log each). |
| Signposts (decor SIGN) and names | **Yes**, milestones at the ends (`SignpostCompat`) | Ours. Country Roads' mid-road signposts are lost. |
| Props: milestones and hidden stashes, gallows, orchards | **No** | Lost, unless D1 picks Country Roads' painter. `StagedScenes.roadside` stays. |
| Banks: hedges, stone walls, fences | **No** | Lost (D1 B would keep them). |
| Wheat fields by the road | **No** | Lost. |
| Wayside camps (structure starts) | **No**, and they're the camp half of the gate | **Off.** Kingdoms already has `WaysideInns` halfway along long King's Roads, and `BanditCamps` by the trade roads. |
| Village streets | Not ours | Kept, if `villageStreets` doesn't depend on the gate (**unknown**). |
| House paths (surveyor's stake) | Not ours | Untouched: player-run, after generation. |

## 4. Decisions

Factors for every choice: fun (is there something to see and do), fit with the lore, cost to build, lag on the Deck,
how it plays with friends on one server, and how other mods do it (Country Roads paints everything at once; MineColonies
has builders lay paths from a list; Settlement Roads paves as you go).

### D1. Who paints a built stretch: Kingdoms' paving or Country Roads' own painter?
- **A. `Roads.java` paving** (Andy's brief). Our code, our look (dirt path, cobble near towns, plank decks, lanterns).
  It's cheap to build and easy to price block by block. But it loses stone bridges, tunnels, boardwalks, hedges and
  props, and Country Roads' routes were planned **expecting** bridges and tunnels, so some stretches will look wrong
  (a ridge climbed straight over, a plank raft across a gorge river).
- **B. Country Roads' live painter** (`RoadPainter.paint(Canvas, ChunkMask, RoadColumns)`, as `Retrofit` does), called
  by us when the frontier passes a chunk. You get its full look, and probably its road perks too (unknown). It's only
  a call into the unchanged jar, so the licence allows it. The costs: we must build its `Canvas`/`RoadColumns` the way
  Retrofit does (unknown how, needs a decompile), we can't price it block by block before painting (price by stretch
  length and kind instead), and a Country Roads update can break it.
- **C. Both**: A for ground runs, B only for bridge, boardwalk and tunnel runs, as step 4 jobs.
- **Pick: A for steps 1 to 3, then C for step 4.** A is what we can price, show and test now. C brings back the big
  crossings later as named jobs, which is where they're most fun.
- *What would change it:* if Andy wants Country Roads' look kept everywhere, B from the start, with pricing by length.

### D2 (Andy's Q1). Roads between unclaimed villages
"Unclaimed" here means either no Kingdoms faction yet (no player has been near, so no `Villages.found`), or a village
faction in no realm.
- **a. Never built** until a faction is at either end. That's the cleanest fit with "the roads stop being kept", the
  cheapest, and the most lag-free. The far world is roadless.
- **b. A worn track first** (step 5): free, ungraded, no bridges, laid as chunks load. The world never looks empty and
  travellers can follow it, but that's a second painter to keep, and the crew's road later has to lay over it.
- **c. Built once any Kingdoms faction holds either end**, villages included (each has its own crew). Every village a
  player has come near starts its own two nearest links (`Roads.wanted` already does this for VILLAGE factions).
- **Pick: c, with b held back as step 5** if new worlds feel bare after a play test. c is what `Roads.wanted()` already
  does, so it's no new rule. And since a village is founded the moment a player comes near, roads start appearing
  around players within a few in-game days.
- *What would change it:* "claims" meaning a **realm** only (kingdom or fief). Then plain villages build nothing, and
  b becomes worth it.

### D3 (Andy's Q2). New worlds start roadless: acceptable?
- **a. Yes.** The first village's crew starts its links on the first day, and the rest follows.
- **b. A head start**: when a faction is founded, its first link's frontier starts some way out (say 128 blocks, its
  "old track") for free.
- **c. Old roads**: existing worlds keep their painted Country Roads. New worlds get a one-off head start for
  kingdoms only (they're old realms; Epic towns).
- **Pick: b.** Day one shouldn't look like a bug ("roads stop at the town gate"). A short free stretch reads as "the
  town's own approach road", and the crew carries on from there.
- *What would change it:* Andy liking the empty-start feel (a frontier world).

### D4 (Andy's Q3). Far roads in unloaded land
- **a. Paid in materials and paved as chunks load, with the crew shown only near players** (Andy's suggestion). The
  frontier moves by the clock, and the chunks behind it are paved when somebody loads them (`Roads` already does that
  last part).
- **b. Only build when loaded**: the crew must physically be there. Roads near no player never grow. Simple and
  honest, but towns away from players stall forever.
- **c. Force-load the frontier chunk** while the crew works. This is the lag that started all this, so no.
- **Pick: a.** It's already how `Roads.pave` works. `Construction.advance` shows the same "catch up by the clock"
  idea for buildings. And it's the only option that costs nothing on the Deck when nobody's there.
- *What would change it:* Andy wanting roads to grow only where someone is playing (then b).

### D5 (Andy's Q4). Material cost and pace
The numbers today: in `Materials`, a road block of cobble, stone bricks, andesite or sandstone costs 1 cobble, while
dirt path, gravel and coarse dirt are free. Plank decks cost ¼ log a plank, a fence ¼ log, and a lantern ¼ log.

A 1,500-block road three wide is about 4,500 surface columns, as `Roads.surface` would lay them:
- **On grassland:** dirt path, coarse dirt and gravel, so almost free. The cost is about 31 lamps (~23 logs) plus any
  plank decks.
- **On mixed land** (say a fifth over rock, plus the 2 × 64 paved blocks near the towns): about 1,000 cobble and
  ~100–150 logs.
- **In desert:** every column is sandstone, so about 4,500 "cobble". That's the oddity noted in section 2.

A 20-villager village makes about 26 rock a day on half-wooded land, so the mixed road is about 40 days of everything
it quarries. A big kingdom (~96 rock a day) needs about 10 days.

- **a. As priced today**, with roads taking their turn in the job list. Grassland roads are near instant, stone roads
  slow.
- **b. Labour as well as stone**: each stretch also costs crew days, say 100 blocks a crew-day, so even free dirt roads
  take time and show progress.
- **c. A share**: a road job may use at most half the day's stone, so the town still grows.
- **Pick: b + c**, with sandstone priced as sand (free) on roads. With b, a free dirt road still visibly grows (15 days
  for 1,500 blocks with one crew). With c, a stone-hungry road never stops a town. The desert fix keeps desert roads
  from being the dearest in the game.
- *What would change it:* Andy wanting roads to be a deliberate big spend (then a, with no share cap, and maybe a
  lord's order to prioritise one).

### D6 (new, Q5). Do King's Roads go through the crews too?
- **a. Yes**, the same frontier and bill for every road. **b. No**: they stay free and instant, and only Country Roads
  routes are built.
- **Pick: a.** Otherwise two neighbouring towns get roads instantly or after weeks, depending on which mod planned the
  route. Players can't see that difference, so it would read as a bug.

### D7 (new, Q6). The Moog's Paths half
- **a. Leave it**: those villages keep their generation-time roads. **b. Make them plan-only too**: out of scope, a
  different mod, and its own work.
- **Pick: a for now.** It doesn't hold chunk workers the way Country Roads does (as far as the crash notes show). Note
  the lopsidedness and revisit after a play test.

### D8. How plan-only is switched
- **a. JVM flags** (`-Dcountryroads.noPaint`, `-Dcountryroads.retrofit.paused`) in the Deck's start script. No code,
  but it's per machine, players' own games differ, and we don't know what `noPaint` skips.
- **b. Config** (`waysideCamps=false` and the like). Only some pieces have a key, and there's no "don't paint" key.
- **c. Our mixin (`PlanOnlyMixin`) with a Kingdoms setting.** Every machine is the same, it can be switched back, and
  it's testable.
- **Pick: c**, with b's `waysideCamps=false` as well, belt and braces.

## 5. Check of this draft

Against Andy's words, line by line:
- "its planned roads go onto a realm's builders' list": yes. Roads become jobs (`RoadWorks`) beside `Works.projects`.
  It's a list of its own, not literally `Works.Project`, and section 2 says why.
- "the builder crews build them over time": steps 2 and 3.
- "as they gain materials": `Materials` and `Storage.take`, with the pace and share in D5.
- The brief's list: generation-time plan-only (step 1, D8), `RoadNetwork.plan(edge)` still used (`CountryRoadsLink`
  kept), the builders taking a road job (section 3, changes 3–5), paving through `Roads.java` (D1 A), Andy's four
  questions (D2–D5), bridges, tunnels and camps (the table), and licensing (Obstacles, D1).

**Confirmed (seen):**
- `CountryRoadsLink.java` (all), `CountryRoadsReady.java` (all), `RoadPool.java` (all), `Roads.java` (1–450, 600–935),
  `Builders.java` (all), `Materials.java` (all), `Works.java` (1–200), `Construction.java` (header, 925–1030),
  `Planner.java` (header), `Production.java` (30–125), `Villages.java` (header), `WaysideInns.java` (header),
  `TownProjects.java` (header and bridge lines), and all of `mixin/countryroads/*`'s headers.
- The Country Roads jar's class list, `fabric.mod.json` (ARR licence, version), its `countryroads.mixins.json`, and
  javap of `EdgePlan`, `RoadGate` (incl. static init: `ON`, `CAP_MS`), `RoadNetwork`, `RoadPainter`, `Retrofit` (calls
  `RoadPainter.paint(Canvas, ChunkMask, RoadColumns)`, reads `Config.roadsInOldChunks`), `Camps`, `GenContext`
  (`skipRoads` bytecode), `Config`, `Tunnels`, `BridgeKit`, and the generation mixins' method names.
- `config/countryroads.json` in the Prism instance.
- `Lore.md` "The shape of the world" (Borderlands line), "Wayside inns", and "The masons' pattern books".
- `Decisions.md` 2026-11-24 (King's Roads to the capital).
- PRs #2860 and #2862 both merged (`gh pr view`).

**Assumed or inferred:**
- That `noMonstersOnRoads`, `roadsOnMaps` and road speed read painted columns kept in the chunk (from the
  `chunkmixin/*` and `RoadColumns` names).
- That Retrofit would paint every chunk that generation skipped (from its name, `roadsInOldChunks` and its painter
  call).
- The cost and production figures: worked out from the constants, before `Tempers` and `Focus` adjustments, with
  assumed land shares (a fifth rock, half wooded).
- That Moog's Paths doesn't gate chunk workers (from the crash notes' focus on Country Roads, not from its code).

**Not checked:**
- No game run and no build (no code was written).
- What `-Dcountryroads.noPaint` and `blockingWait` actually do, how `ChunkStatusTasksMixin` decides to paint, how
  Retrofit chooses chunks and builds its `Canvas`, and whether `StreetPainter` needs the gate. None of these were
  decompiled past signatures.
- `Roads.command` (`roads`) is ops-only (`LEVEL_GAMEMASTERS`, `Roads.java:1118`), so it's fine as a step 2 check. For
  players, progress belongs in a UI (standing ruling: no slash commands for player features), e.g. the town board.
- `Journeys`, `Caravans` and `Milestones` were read only through `Roads.ahead`'s doc. That an **unpaved** route still
  works for them is inferred.

## Questions for Andy

1. **Unclaimed villages (D2):** build a road once any Kingdoms faction holds either end (any village a player has come
   near), never between unvisited ones, with free worn tracks held back as a later step? *Recommended: yes.*
2. **Roadless start (D3):** give each newly founded town a short free stretch of road out of its gate (~128 blocks),
   with its crew carrying on from there? *Recommended: yes.*
3. **Unloaded land (D4):** progress is paid by the clock, chunks are paved when they load, and the road gang is only
   seen near players? *Recommended: yes, as you suggested.*
4. **Cost and pace (D5):** stone as priced today, plus crew time (~100 blocks a crew-day), a road taking at most half a
   day's stone, and desert sandstone counted as free sand? *Recommended: yes.*
5. **King's Roads too (D6):** Kingdoms' own roads stop being free and instant and go through the crews as well?
   *Recommended: yes.*
6. **Moog's Paths villages (D7):** leave their generation-time roads alone for now? *Recommended: yes.*
7. **Bridges and tunnels (D1):** plank decks and over-the-ridge roads in the first pass, then bridges and tunnels as
   their own dearer jobs, painted by Country Roads' own painter? Or Country Roads' painter for everything from the
   start? *Recommended: the first.*
8. **Lore:** approve "Who keeps the roads" (new)?
