# Real day and night on every world, from the solar system

Andy (2026-12-06): "Can there be realistic day and night depending on where the sun is now that we have a solar system?
Or would that have to be a shader trick?" Then, with a clip of flying out to deep space: "yes draft it, and we added a
realistic space for flight and other outer world travel, so the rotation can be scaled off that realistically".

The clip (14 s, frames read at 2 a second): flying up and out ("Leaving Home", "LEFT HOME"), home round and textured
behind ("here we are ... my planets round, much better"), hovering in deep space ("HOME 110 m, keep flying in to land")
with a glowing square sun beside the player, and "let's see now if we can go to a neighboring area in space".

Status: plan only, parked on the vault by Andy (2026-12-06: "leave it as a plan and put it on the vault"). Every
question is answered (see "Andy's answers" at the end). Nothing is built.

---

## 1. The problem, where it lives, and the plan

### What Andy wants
Each world's day and night should come from where it is in the solar system and how it turns, not borrowed from home.
The length of each world's day should come from the sizes and distances in the deep space we built (`SpaceFlight`),
and it should be real game time (sky light, mobs, beds), not a shader effect.

### Who it's for
Anyone who leaves home: Z Fighters and other flyers (deep space, mid to late game, from level 15 for the Pale Moon), pod
pilots (`ZFighterPodTrip`), and anyone born on a far world. It is Act III of the Retaking ("Lights in the Sky": the pods,
the Maw and the far worlds). The Verdant (fed by the sun) and the Warrior-born (quickened by the night and the full moon)
feel it most.

### Where it lives in the lore (`docs/vault/Live/Lore.md`, "The far worlds")
- "**The Pale Moon**: grey dust under a black sky" (moon.json already has a black sky).
- "**Cinder**: the world nearest the sun, all lava and ore." (a clash, see section 2)
- "Over all of it, in the same place day and night, hangs a **blue giant with a ring**: the Verdant World is its moon.
  The Verdant tell the time of year by how the ring lies." That says the Verdant World is tidally locked to the giant
  and that it has a year.
- "**The Hollow** ... Out past the last orbits, across the sky from the Maw, a sun burned out long ago". The lore
  already speaks of orbits.
- "The Verdant are fed by the sun and flag a little at night. The Warrior-born are quickened by the open night sky, most
  of all under the full moon" ("What the blood and the gifts do under strain").

A new paragraph, **Days on the far worlds** (new), is at the end of this doc and appended to `Lore.md`.

### What we have to build with (all seen in the code)
There are already **three layouts of the solar system, and they disagree**:

| Where | What it shows | Code |
|---|---|---|
| The pod's star map | A real sun-centred system: the sun in the middle, then Cinder (26 px), Home (46) with the Pale Moon going round it, Rustfall (64), Glacia (80), the Verdant World (94) round the blue giant, the Maw still in a corner, the Hollow and the Black Reef past the outer orbits. Everything turns on its orbit. | `ZFighterStarMapScreen.ORBITS`, `HOME_ORBIT`, `MOON_ORBIT` (`src/client/.../zfighter/ZFighterStarMapScreen.java:46-56`) |
| Deep space (what you fly in) | Home at the middle (radius 250 blocks). The six far worlds stand still in a flat ring round it, 900 to 2700 blocks out, set by their sky place (right ascension) laid **flat** (x, z) with declination as a small height. **There is no sun in it.** The sun is drawn on the sky dome and circles round you once a home day, as it does over home. | `SpaceFlight.DISTANCE`, `RADIUS`, `planet()` (`SpaceFlight.java:98-99, 230-233`); `HighSkyClient.render` (`HighSkyClient.java:190-209`) |
| The lights in home's night sky | Each world is a fixed point among the stars, its right ascension laid in the **upright** plane the sun turns in. | `PodScope.RA_DEC`, `PodScope.direction` (`PodScope.java:37-39, 69-74`), `SkyPlanets` |

Other things to build on:
- **26.3 day and night is data.** A *timeline* drives the sun angle, moon angle, star angle, sky light level, sky and
  fog colour, monsters burning and more, over `period_ticks`, on a *world clock*. We already ship one: `timeline/future_night.json`
  (`"clock": "minecraft:overworld"`, `"period_ticks": 24000`, tracks incl. `visual/sun_angle`,
  `gameplay/sky_light_level`, `gameplay/monsters_burn`), tagged into `#jaymospowers:in_future`. Each dimension type
  names its `default_clock` and its `timelines` tag.
- **Clocks can be driven from code.** `ServerClockManager` has `setRate`, `setTotalTicks`, `addTicks`, `setPaused`
  (used in `Timelapse`, `CoffinRest`, `Nightfalls`, `ChronoWindDay`, `CelestialCommand`). Registry key
  `Registries.WORLD_CLOCK`, class `net.minecraft.world.clock.WorldClock`.
- **Today every far world shares home's day.** `moon`, `rustfall`, `glacia`, `verdant_world`, `giant_ring` and
  `deep_space` all have `"default_clock": "minecraft:overworld"` and `"timelines": "#minecraft:in_overworld"`.
  `cinder`, `maw` and `black_reef` have `has_fixed_time: true` (no day at all).
- **How worlds are drawn from space.** `HighSkyClient.far()` lays a flat 16-pixel picture from the atlas
  (`textures/environment/high_sky.png`) on an 8 x 8 grid facing you, all one brightness: **no lit side, no dark side,
  and it never turns.** Only the planet curve under the high sky is lit by the time of day (`HighSkyClient.planet()`).
- **The square sun and moon in your clip.** Our deep-space sun is a round disc with two glare spikes
  (`HighSkyClient.sun()`, atlas cell 48,16). Because `deep_space` uses the overworld timelines and the default sky,
  the game's own square sun and moon are drawn too. In frame 2 a square grey moon shows top right, and in frame 6 the
  sun is a square. That fits the game's own sun and moon, but I didn't check it in a running game.
- **Far worlds have one landing.** Flying into a far world from any side brings you down over the same landing
  (`SpaceFlight` `Approach`, `ZFighterPodTrip.ground`). Home is different: where you go in sets where you come down
  (`homeFacing`, `homeSpot`, a flat map laid over home's top cap, a quarter lean per `HOME_SPREAD` 4000 blocks).
- Verdant sun strength and Warrior-born moon strength (`ZFighterSunMoon`) only count **in the Overworld**
  (`ZFighterSunMoon.java:83`).
- Kingdoms' real night sky (`SkyMath`, `Celestial`) runs at latitude 45 with a 365-day star year
  (`Celestial.DAY_SHIFT_DEG = 0.9856`). Seasons run an 84-day year (`docs/Seasons-Plan.md`).

### Three rules for living things
Not a creature or way of life. Skipped.

### Obstacles
- **Deep space is a flat slab.** `deep_space.json` is 1536 tall (y -512 to 1024), and the worlds sit 900 to 2700
  blocks out. An orbital plane has to lie flat (x, z). An upright one, as the sky uses, doesn't fit.
- **Home's map sits on its top cap.** Flying up from the Overworld comes out over home's top with home below you. If
  home really turned under a fixed sun, that cap would swing round to the side and the far side. You'd come out
  sideways in deep space, and the flat map only covers the top cap (`MOST_LEAN`).
- **"Time" code reads home's clock.** 183 calls to `getOverworldClockTime` (26 of them in Z Fighter, space and
  far-world code). On a far world with its own day, anything that reads home's clock keeps home's hours.
- **Sleeping.** Moon, Rustfall, Glacia and Verdant allow beds `when_dark`. Today a sleep there moves home's clock
  (shared). Unknown: how vanilla 26.3 sleep picks which clock to skip when a world has its own.
- **Not available in this session:** the 26.3 sources (no Gradle cache). Before building: `./gradlew genSources`, then
  read the vanilla overworld day timeline (to copy its keyframes), `WorldClock`'s codec (is `world_clock` a data-pack
  registry?), and whether a timeline can start part-way through its period.

### Roadmap (most noticed first)

**Step 1, simplest first step: each far world gets its own length of day.** *(Data only, no Java.)*
One timeline per world (`timeline/pale_moon_day.json`, `rustfall_day.json`, `glacia_day.json`, `verdant_day.json`,
`ring_day.json`): vanilla's day keyframes stretched to that world's day length (`period_ticks`), still on
`minecraft:overworld`'s clock, each in its own tag (`#jaymospowers:in_rustfall` ...), and each dimension type pointed at
its tag. Sky light, mobs, the sun's and stars' turning, monsters burning, sky colour and beds then follow the world's
own day, because the game already runs on it.
*Check:* build; then in game `/execute in jaymospowers:rustfall run time query daytime` against home, and watch the
sun set on Rustfall while home is still at noon.

**Step 2: the sun is a real thing in deep space, and worlds are lit from it.**
- Deep space stops drawing the game's square sun and moon (deep_space's own timeline with no sun or moon, or our sky
  mixin there).
- `HighSkyClient.far()`: shade each cell of the 8 x 8 grid by how much that part of the ball faces the sun, so every
  world shows a lit half, a night half and a soft line between. Home's night side gets faint city lights. Worlds turn:
  the picture slides across the ball at that world's day speed. This colours the existing grid. No shader.
- The sun stays one direction for everyone in deep space (it is far), drawn bigger and glaring, with the same
  direction lighting every world.
*Check:* fly out at noon and at midnight; home's lit side faces the sun, and the night side faces you at midnight.

**Step 3: one solar model, so the three layouts agree.** A shared class (`power/zfighter/sky/Solar.java`) holds the
system as the star map has it (orbit sizes, which world circles which, day lengths). It answers: the sun's direction
from any world at a time, the sun's size seen from there (bigger at Cinder, smaller at Glacia), each world's phase as
seen from another. The star map, the deep-space sky and the night-sky lights all read from it. This also fixes the
lights in home's sky not lining up with where the worlds really hang in deep space (the upright plane against the flat
one, see the table).
*Check:* a test that the sky light's direction from home and the deep-space direction to the world agree, for every
world, at several times.

**Step 4: what you see from each world.** On the Pale Moon, home hangs in the same place in its black sky, waxing and
waning. On the Verdant World the giant is already said to hang fixed. The sun is drawn at its true size for that
world's distance (a scale mixin on the sun, like Kingdoms' `MoonSkyMixin` does for the moon). The Verdant's sun
strength and the Warrior-born's night strength (`ZFighterSunMoon`) count under any world's open sky by that world's own
day, not only home's.

**Step 5 (Andy's pick, big): the worlds move on their orbits.** Deep space becomes sun-centred like the star map, and the
worlds go round on a flat plane at Kepler speeds. Destinations move, the sky lights wander slowly against the stars,
and a pod trip's length depends on the season. See section 4, choice A.

### The numbers, scaled off deep space
Home's day is fixed at 24,000 ticks (20 minutes), since Seasons, sleep and everything else hang on it.

| World | Rule (why) | Day length | Day / night (real minutes) |
|---|---|---|---|
| Pale Moon | **Tidally locked to home** (a moon keeps one face to its planet). Its day is its month. Anchored to the vanilla moon's 8-phase cycle, so the Pale Moon's phase from home and its own day agree. | 8 home days, 192,000 ticks | 80 / 80 |
| Verdant World | **Tidally locked to the blue giant** (lore: the giant hangs "in the same place day and night"). Day = its orbit round the giant, by Kepler from the Pale Moon's orbit: home's mass from the moon (900 blocks, 8 days), the giant's from its size (radius 170 against home's 250) at home's density, orbit 424 blocks (`GIANT_BEYOND` 420, `GIANT_RISE` 60). | 4.6 home days, about 111,000 ticks (9.2 days if the giant is a light gas world, a quarter of home's density) | 46 / 46 |
| Giant's ring | Drifts going round the giant just outside its clouds (about 1.5 giant radii): Kepler again. | about 2.2 home days, 52,000 ticks | 22 / 22 |
| Rustfall | Spins freely. **Same speed at the equator as home**: a smaller world turns round faster (radius 75 against 250). | 0.3 home days, 7,200 ticks | 3 / 3 |
| Glacia | Same rule (radius 85). | 0.34 home days, 8,160 ticks | 3.4 / 3.4 |
| Cinder, the Maw, the Black Reef | Stay without a day: Cinder is caves under a roof, the Maw a broken wreck, the Reef out past the Hollow. | fixed | - |
| Deep space | No day: the sun always shines out there. Fixed bright time, dark only in home's shadow (client side, later). | fixed | - |

Years, if wanted later (Kepler on the star map's orbit sizes, home = the 84-day Seasons year): Cinder 36 days,
Rustfall 138, Glacia 193, the Verdant World (with its giant) 245.

Sun size seen from each world (against home's, by the star map's distances): Cinder 1.8 times, Pale Moon 1, Rustfall
0.72, Glacia 0.58, the Verdant World 0.49.

---

## 2. The sceptic

**Clashes to settle (not smoothed over):**
1. **Cinder "nearest the sun" against where its light is.** Cinder's sky place (RA 170, Dec 14) puts it highest at
   about tick 17,300, close to midnight: opposite the sun. A world nearer the sun than home can never be seen at
   midnight. Fix one of: move Cinder's light to the dusk sky as an evening star (RA about 40, seen low in the west after
   sunset; it moves its deep-space place, the pod scope's aim and the telescope hunt for it), or reword the lore.
   The star map already has it nearest (26 px).
2. **The three layouts** (table above). The star map is sun-centred and moving, deep space is home-centred and still,
   and the sky lights use another plane. Any "realistic" claim breaks where they meet. Step 3 makes them one.
3. **Two years.** Kingdoms' stars turn on a 365-day year, Seasons on 84. Out of scope here, but the Verdant "telling the
   time of year by the ring" and any far-world year would pick one. Recommended: 84 (it's what players feel).
4. **Two skies at home.** Powers' world lights (`PodScope`) assume the sun goes straight overhead (the equator), and
   Kingdoms' stars sit at latitude 45. The lights don't wheel with the stars quite right. Out of scope; noted.

**Assumptions that might be wrong:**
- That realistic means *derived*. Real planets' spins aren't set by size: the "same equator speed" rule is our own
  rule, picked because it comes from deep space as Andy asked. Kepler and tidal locking are real physics.
- That 3-minute days on Rustfall and Glacia are fun. Mobs come and go fast, and beds are barely worth it. They are
  visible proof you're elsewhere, but it can feel twitchy.
- That 46-minute nights on the Verdant World are acceptable for a people "fed by the sun". It's their home world in
  lore, so it should feel right there. Long nights on their own world are a strong story beat, or a nuisance.
- That the Pale Moon is the moon in home's sky. If the vanilla moon is a different body, the Pale Moon's 8-day anchor
  goes.

**Risks:**
- **Code that reads home's clock on a far world** gets the wrong hour (183 calls overall). Step 1 needs a pass over the
  far-world code (raiders, missions, Verdant/Warrior strength, the sky lights) to read the world's own time.
- **Friends on one server:** with shared-clock timelines (step 1), sleeping on Rustfall still skips home's clock for
  everyone, as it does today. With per-world clocks it wouldn't, but then home's and the world's skip rules need writing.
- **Lag:** none from step 1 (data). Step 2 shades 64 cells x 9 bodies a frame: trivial. Step 5 moves destinations
  every tick: cheap in maths, but every "where is it" call becomes time-dependent.
- **Too big for one PR:** steps 1-2 are one PR each. Step 3 touches Powers' star map, sky lights, pod scope and deep
  space. Step 5 is its own project.

**Missed opportunities:**
- `ZFighterSunMoon` only works in the Overworld. With real days, a Verdant fighter drinking the sun on Rustfall's
  short days, or under the Verdant World's long day, is a reason to go.
- The Pale Moon's long night (80 minutes) is the Ocellan's and the Endermen's time. Undersky's false blue sky means more
  when the real one is black for an hour and a half.
- Home seen from the Pale Moon, full and fixed in the sky, is the money shot for the space trip.
- Telescopes (`PodScope`) could show phases.

---

## 3. Keep what works

**Must stay:**
- Flying up out of home comes out over the place you left, with home below you (`SpaceFlight.homeExit`,
  `homeFacing`, `homeSpot`). The seamless crossing (`Seamless`).
- Every world's place in deep space and its experience level (`DISTANCE`, `RADIUS`, `LEVELS`, Andy 2026-12-03 "keep the
  xp req").
- The worlds' sky lights and the telescope hunt (`PodScope.RA_DEC`, `SkyPlanets`), except Cinder if Andy moves it.
- The star map's look and order (`ZFighterStarMapScreen`).
- Home's 24,000-tick day and everything on it (Seasons, Timelapse, Nightfalls, CoffinRest, ChronoWindDay).
- The round planets in deep space ("my planets round, much better").

**What holds it back:** no sun body in deep space; flat unlit pictures; one shared clock; three layouts.

**Focused changes, in order:**
1. `src/main/resources/data/jaymospowers/timeline/<world>_day.json` + `tags/timeline/in_<world>.json`; edit
   `dimension_type/{moon,rustfall,glacia,verdant_world,giant_ring}.json` `timelines`. (New files beside
   `future_night.json`, same shape.)
2. `dimension_type/deep_space.json`: its own fixed-day timeline, so the square sun and moon go and sky light stays full.
3. `HighSkyClient.far()`: a lit/dark colour per grid cell from the sun's direction. A sliding texture offset for spin.
   `HighSkyClient.sun()` unchanged apart from size.
4. New `power/zfighter/sky/Solar.java` (common side): day lengths, sun direction and size per world. `SkyPlanets`,
   `PodScope.direction`, `HighSkyClient`, `ZFighterStarMapScreen` read from it instead of their own constants.
5. `ZFighterSunMoon` (line 83): any world with open sky, by that level's own day.
6. A mixin beside `MoonSkyMixin`'s pattern to size the sun per world.

---

## 4. Decisions, as a specialist would make them

Factors: fun and feel, fit with the lore, cost to build, lag, friends on one server, what space mods do (Ad Astra,
Galacticraft: per-planet day lengths and a sun sized by distance are standard; moving planets are rare).

**A. How "real" deep space is.**
- *A1. Home-centred, sun circling (as now), everything lit from it.* Keeps flying up with home below you, keeps every
  destination still. The sun goes round once in 20 minutes while you hover: what you'd see from a frame turning with
  home. Cheap.
- *A2. Sun fixed, home spins, worlds still.* Truer. Home's map cap swings round with the time of day, so you'd come out
  sideways at dusk and on the far side at midnight. The camera jumps on the way out. Medium cost.
- *A3. Sun-centred, worlds on orbits (the star map, for real).* Truest. Destinations move, pod trips depend on the date,
  the sky lights wander. The biggest cost, and the most to go wrong.
- **Recommend A1 now, A3 as a later step** if Andy wants the worlds moving. A2 pays most of A3's cost for little of its
  wonder.
- *Would change the pick:* Andy saying "I want to see the worlds move" (A3), or "flying out sideways is fine" (A2).

**B. Shared clock + stretched timeline, or a clock per world.**
- *B1. Timelines on home's clock with their own period.* Data only. The world's day always lines up with home's day
  count, and sleeping there skips home's time (as now).
- *B2. A world clock per world.* Each world's time runs and can be slept through on its own. Needs `world_clock` to be a
  data registry (unchecked) and our own sleep rule per world.
- **Recommend B1 for step 1**, B2 later only if sleeping on far worlds becomes a problem with friends.

**C. Free-spinning worlds' day rule.**
- *C1. Same equator speed as home* (Rustfall 6 min, Glacia 6.8 min days). Derived from deep space, as asked.
- *C2. Same day as home* (20 min). Nothing changes there but the sun's size.
- *C3. Hand-picked* (say Rustfall 30 min, Glacia 40 min: long cold nights on the ice world).
- **Recommend C1**, with C3 as the fallback if 3-minute nights feel twitchy in play.

**D. Cinder.** *D1: move its light to the dusk sky (evening star)*, or *D2: drop "nearest the sun" from the lore*.
**Recommend D1:** it keeps the lore, and an evening star is real astronomy players can find.

---

## 5. Self-check

Andy's words, line by line:
- "realistic day and night depending on where the sun is": steps 1, 2 and 4, the sun's direction, day lengths and sun
  size per world.
- "now that we have a solar system": section 1 table; step 3 makes the three layouts one system.
- "or would that have to be a shader trick": not a shader. Real clocks and timelines, plus colouring the planets'
  existing grid. Only soft glow at the day/night line or light through air would want shader work.
- "the rotation can be scaled off that realistically": the numbers table. Moons by Kepler from deep space's distances,
  free worlds by size. Where the rule is ours, not physics, it says so.
- The clip: round planets kept; the square sun and moon in deep space are dealt with in step 2.

**Confirmed (seen):**
- Timeline shape and tracks: `src/main/resources/data/jaymospowers/timeline/future_night.json`, tag
  `tags/timeline/in_future.json`, `dimension_type/future.json:48,62`.
- Each far world's clock and timelines: `dimension_type/*.json` (listed above).
- Deep space layout: `SpaceFlight.java:98-99, 230-233, 286-301`; sky lights: `PodScope.java:37-39, 69-74`;
  sky drawing: `HighSkyClient.java:60-66, 190-227, 278-345`.
- The star map's sun-centred orbits: `ZFighterStarMapScreen.java:22-60`.
- Clock API in use: `kingdoms/.../Timelapse.java:64-143`, `CoffinRest.java:97`, `ChronoWindDay.java:157-159`,
  `CelestialCommand.java:101-157`.
- `ZFighterSunMoon.java:83` (Overworld only). `Celestial.java:13-19` (latitude 45, 365-day star year).
- Lore: "The star map" list, "The Verdant World's far country", "The Hollow", "What the blood and the gifts do under
  strain".
- Cinder's highest point near midnight: worked from `PodScope.direction` with RA 170, Dec 14 (tick about 17,300).
- The atlas's sun is a round disc (looked at `high_sky.png`).

**Assumed or inferred:**
- The square sun and moon in the clip are the game's own, drawn because deep space uses the overworld sky (not seen in
  a running game).
- A timeline with a `period_ticks` longer than 24,000 on the overworld clock stretches the day as wanted (the field
  exists; I haven't seen one longer than 24,000 work).
- The milky-way backdrop in the clip isn't ours: I found no milky way or nebula in our sky code. Probably a shader
  pack or another mod.
- Kepler numbers rest on the giant having home's density (or a quarter of it). The game has no masses: that's ours.

**Not checked:**
- The 26.3 sources (none in this session): the vanilla day timeline's keyframes, whether `world_clock` is a data
  registry, whether a timeline can start part-way, how sleep picks a clock, whether a sun-size attribute exists.
- No game run. Nothing built.
- Whether "Hail" (Decisions 2026-11-23, a Frostborn world) exists as a dimension yet: not in `dimension_type/`, so it
  is left out.

---

## 6. Tides from the Pale Moon (Andy, 2026-12-06)

Andy, answering "Is the Pale Moon the moon in home's sky?": "yes and that moon's proximity should actually change tide
for darktide's abilities and otherwise, like the real world".

### What we have
- **Kingdoms already moves the moon round the sky on an 8-day month.** `SunMoon.elongation` (`kingdoms/.../astronomy/SunMoon.java`)
  puts the moon 45 degrees further from the sun each day: beside it at the new moon, opposite at the full moon. The game's
  moon is drawn there (`SunMoon.addLayers`, through `EnvironmentAttributeSystemBuilderMixin`), and `DarkNights` takes its
  moonlight from there. So the Pale Moon already moves in home's sky. Only its distance is missing.
- **Darktide's tide today is on or off by phase.** `DarktideFlow.tide` (`DarktideFlow.java:108-114`): `HIGH` on phases
  0, 3, 4, 7, otherwise `LOW`. `HIGH` makes moves reach 1.25 times as far (`HIGH_TIDE_REACH`). Fixed-time worlds are
  always `LOW`. (The real world's strong tides come at new and full moon. 0 and 4 are right; 3 and 7 are crescents and
  gibbous, while 1 and 5, just as close to full and new, are left out.)
- `DarktideFlow.night` reads the clock in 24,000-tick days (`DarktideFlow.java:57-66`): on a world with its own day
  length (step 1) it has to read that world's day instead. Fishing's dawn and dusk (`FishWaters`, 23,000-1,500 and
  11,000-13,500) is the same.
- Fishing already bites more at dawn, dusk and in rain (`FishWaters.DAWN_DUSK_BITES` 1.6). There are crab pots
  (`CrabPotEntity`) and flotsam (`Flotsam`).
- Powers and Kingdoms build separately. Kingdoms reaches Powers only through `PowersCompat`, so Powers can't call
  `SunMoon`.
- Decisions 2026-11-09: Realistic Water (moving real water) was "way too laggy, scratch this".

### How real tides work, scaled to our sky
- **The pull goes with the cube of the distance.** The sun's pull on the sea is about 0.46 of the moon's.
- **Two high waters a day**, when the moon is overhead and when it is underfoot. Because the moon falls 45 degrees
  behind the sun each day, a "moon day" is 24,000 x 8/7 = **27,430 ticks**, so high water comes every **13,700 ticks**
  (about 11.4 minutes), 3,000 ticks later each day.
- **Spring and neap.** At new and full moon the sun and moon pull together: range 1 + 0.46 = **1.46**. At the quarters
  they pull across each other: **0.54**.
- **Proximity (what Andy asked for).** The real moon's orbit is a stretched circle (eccentricity 0.055): its distance
  goes from 0.945 to 1.055 of the middle and back over the *anomalistic month* (27.55 days, a bit shorter than the
  29.53-day phase month). Pull goes from 1.19 at the nearest to 0.85 at the farthest. When the nearest point falls on a
  new or full moon you get **king tides** (perigean spring tides) and a **supermoon** (about 14% bigger in the sky).
- **Scaled:** the Pale Moon's distance from home is 850 to 950 blocks (`SpaceFlight.DISTANCE[0]` 900, plus or minus 5.5%). Its
  near-far cycle is **7.4 home days** (177,600 ticks), against the 8-day phase cycle. That ratio puts king tides about
  every **49 home days**, close to the real world's spacing scaled to the 84-day Seasons year (411 real days against 365),
  so about twice a year, each lasting two or three days.

The tide at a moment, everywhere on home (one number, no blocks read):

    height = (900 / distance)^3 x cos(2 x moon's hour angle) + 0.46 x cos(2 x sun's hour angle)

It runs from about -1.74 to +1.74 at king tides, and from -0.54 to +0.54 at neaps. It is **rising (flood)** or
**falling (ebb)** by its slope. **Slack water** is the turn.

### The plan
**T1. One tide model, in Powers.** A new `power/zfighter/sky/Solar.java` (the same class step 3 makes) gives
`Solar.moonDistance(level)`, `Solar.tide(level)` (height, scaled 0-1), `Solar.flooding(level)`, `Solar.kingTide(level)`,
and `Solar.dayFraction(level)` (each world's own time of day, for step 1). It uses the same 8-day orbit numbers as
Kingdoms' `SunMoon` (`DEGREES_PER_DAY`, `PHASE_CENTRE` 18,000), so the moon you see and the tide agree. A test pins
them together.
*Check:* a unit test over 120 home days: two high waters a home day and a bit, spring larger than neap, king tides
about every 49 days.

**T2. Darktide reads the real tide.** (`DarktideFlow`, `DarktideMoves`)
- Reach grows with the tide's height: 1.0 at low water, 1.25 at a spring high (today's number), up to 1.4 at a king
  tide high. **No penalty at low water**, keeping the spirit of the Darktide picks' "no daylight drain".
- The current matters: **Black Tide** (the rolling wave) hits harder and rolls further on the flood. **Undertow** (sinking into
  water or shadow and coming up where you look) reaches
  further on the ebb. Slack water is neither.
- Flow in water: the same gains, times 1.0 to 1.5 with the tide's height (it is fuller when the sea is up).
- At Flow 100 the "spring tide" big move stays as it is (that's the power's own spring tide). During a real king
  tide, Flow fills a quarter faster.
- `night()` and `tide()` move to `Solar` so they work on worlds with their own day.
*Check:* in game, `/time add` through a moon day and watch reach and Flow follow the height. A Darktide HUD tide mark
(T5).

**T3. The far worlds' tides.** The Pale Moon has no sea. **The Verdant World is locked to its giant**, so the giant's
bulge never moves: a steady high water, never turning (a Darktide user there always has the flood's height but no
ebb or flood). Rustfall and Glacia have no moon: only the sun's small tide, turning every half of their 3-minute day.
Cinder, the Maw and deep space: none. Glacia's sea is frozen in the lore, but the tide still rises under the ice.

**T4. Tides for everyone (the "otherwise").**
- **Fishing:** fish bite more while the water is moving (the middle of the flood or ebb, up to 1.3 times) and less at
  slack water (0.85), next to dawn and dusk. A king tide brings in the big fish (`FishLegends` a little likelier).
- **Crab pots** fill more on the flood. **Flotsam** washes up on beaches at the top of a spring high water.
- **Drowned** come up more on a high tide at night, most at a king tide.
- **Boats** near a coast feel the tidal current: a small push along the shore, one way on the flood and the other on
  the ebb, strongest mid-tide.
- **Kingdoms' Tideborn** (through `PowersCompat`): stronger in sea water at spring and king tides. Their elders keep the
  tide tables.
- **The supermoon:** at the moon's nearest the moon is drawn up to 14% bigger (Kingdoms' `MoonSkyMixin` already scales
  the moon, for lunar events). The Super Blood Moon could fall only on a perigee full moon.

**T5. Telling the tide.** A tide mark on the Darktide HUD (`DarktideHud`: a line on the Flow chip's water). A tide
table in the almanac or a fisherman's talk: tonight's high water, and when the next king tide comes.

**T6 (Andy's pick, risky): the sea really rises and falls.** A 1-block rise and fall of the sea's edge on beaches near
players, at most a few hundred blocks a minute, only where the water meets sand or gravel. Recommended **not now**:
Realistic Water was scratched for lag, and changing coast blocks under someone's build is a griefing risk. T1-T5 make
the tide felt without moving a block.

### The Pale Moon moves in deep space
If the moon you see goes round the sky every 8 days, its world in deep space has to go round home every 8 days too,
or flying to "the moon" won't point where it is in the sky. It's the one exception to "worlds stand still" (answer 1).
It is slow: 900 blocks out, one lap in 192,000 ticks is about 0.03 blocks a tick (a walk is 4 blocks a second), so it
is easy to fly to. Its distance swings 850 to 950 with the tides. Its fixed light in home's sky (`SkyPlanets`
`SPOTS[0]`, `PodScope.RA_DEC[0]`) goes, because the moon itself is that light. The Pale Moon's chart is then read by
watching the moon through a telescope (`PodScope`), and `HighSkyClient`'s close Pale Moon in the high sky sits where
the moon is.

### The sceptic, on tides
- **It never shows the water moving** (unless T6). Players learn the tide from Darktide, fishing, boats and the moon's
  size. That's the honest trade for no lag.
- **Two moons in the code.** Kingdoms' `SunMoon` draws the moon and Powers' `Solar` would compute the tides from a copy
  of its numbers. A test keeps them equal, and Kingdoms could read Powers' model through `PowersCompat` when Powers is
  there (Powers must work alone).
- **The phase mapping fix changes Darktide's balance.** Today half of the 8 phases give 1.25 reach. Under the real
  model, high water happens twice a day every day, but with a much smaller reach gain at neaps. On average it should
  come out about even, but players used to "full moon = strong" will notice the daily rhythm.
- **Tidal currents on boats** could annoy people sailing (Kingdoms sailing, sea events). Keep it small and coastal only.

### Choices
- **Moon distance near-far cycle:** 7.4 days (real spacing scaled to the Seasons year, king tides about every 49 days)
  against, say, 6 days (king tides about every 24 days, more often, less special). *Recommend 7.4.*
- **Darktide at low water:** no change (recommended), against a small penalty for realism.
- **Water moving (T6):** not now (recommended), against trying it behind a setting.

---

## Andy's answers (2026-12-06)

1. Deep space stays home-centred with the sun circling (A1): "ok". Moving the worlds on their orbits can come later.
2. Rustfall's and Glacia's 3-minute days (C1): "keep them".
3. The Verdant World: "46+46".
4. The Pale Moon is the moon in home's sky: "yes and that moon's proximity should actually change tide for darktide's
   abilities and otherwise, like the real world" (section 6).
5. Cinder becomes the evening star: "evening works".
6. Sleeping on a far world: "your choice". **Claude's pick:** as now (B1, a stretched day on home's clock; sleeping
   there skips home's time). A clock per world only if it causes trouble with friends.

### Second round (2026-12-06, through the app)

7. The Pale Moon goes round home in deep space once every 8 home days: **yes, it orbits**.
8. Tide effects for everyone: **all of them**: fishing and crab pots, flotsam and drowned, Tideborn and the supermoon,
   and boat currents.
9. The sea really rising and falling (T6): **try it behind a setting** (off by default, so it can be tested for lag).
10. Build now? **No: "leave it as a plan and put it on the vault".**

### Built (2026-12-07, Andy: "Start work on this")
The first two steps of the build order, in one PR:
- **Each far world's own day.** `tools/gen_far_days.py` stretches the game's day timeline (`data/minecraft/timeline/day.json`
  from the 26.3 jar) over each world's day: `timeline/<world>_day.json`, `tags/timeline/in_<world>.json`, and the
  dimension types point at them. The Pale Moon 192,000 ticks (its noon on home's full-moon midnight), the Verdant
  World 110,400, the ring 52,800, Rustfall 7,200, Glacia 8,160.
- **Sleeping (answer 6, "your choice"): changed from the pick above.** The 26.3 sources show time markers (wake-up,
  noon and the rest) are kept per clock, across every timeline on it. A far world's day on home's clock could carry no
  wake-up of its own without overwriting home's, so sleeping there would wake you at home's morning, which could be
  Rustfall's night. Since `world_clock` is a data-pack registry, the Verdant World, the ring, Rustfall and Glacia each
  get a clock of their own (`world_clock/<world>.json`): sleeping there wakes at that world's morning, and home's time
  is left alone. The Pale Moon stays on home's clock, to keep in step with the moon's phases; a sleep there wakes at
  home's morning.
- **The tide model** (`core/Solar`): the moon's place (the same numbers as Kingdoms' `SunMoon`), its distance
  (850-950 blocks on a 7.4-day cycle), the tide's height, flood and ebb, and king tides (`KING_RANGE` 1.62: about
  every 48 home days, on two months' full or new moons running). `Solar.dayTime` reads any world's time of day.
- **Darktide reads it** (`DarktideFlow`): see `docs/darktide.md`, "The tide".
- Water light beams underwater lean with the world's own sun (`WetClient`).

### Built (2026-12-07, second PR: the Pale Moon's orbit and deep space's sun)
Andy, in the app: carry on as a new branch and PR (`claude/solar-moon-orbit`, merged after #2898).
- **The Pale Moon orbits** (build order 3): `SpaceFlight.planet(MOON, time)` puts it out the way of
  `Solar.elongation` (laid flat like every world's right ascension) at `Solar.moonDistance`, at the worlds' base
  height (declination 0, so it never nears deep space's floor). Home's clock reaches `planet` through
  `SpaceFlight.clock`, set each tick by the server and the client.
- Its fixed light is dropped: `SkyPlanets` draws no point for it, `PodScope.RA_DEC[0]` is unused, and the telescope
  aims at the moon where the sky draws it (`MOON_ANGLE`, so Kingdoms' month when Kingdoms is loaded; the game's own
  full-opposite moon without it). The moon counts by day too, away from the sun's glare (`MOON_GLARE` 30 degrees).
  The stargazer's hint for it says it is the moon. `HighSkyClient`'s near Pale Moon follows the month.
- **Deep space's sun** (build order 4). Asked Andy which way it shines; answer: **"Still sun, true phases"**: it stands
  at right ascension 0 (+z), so every world's lit side is its phase from home. Deep space's dimension type has
  `skybox: none` (no square sun, moon or stars of the game's); `HighSkyClient` draws the sun 1.5x and still, the stars
  still, and shades each world's grid by the sun's height over that part of its ball (per corner, so the line runs
  smooth). Home's lit half faces the still sun, and its city lights (220 warm points off the poles) turn with home
  once a home day on the night side. The blue giant is a star and isn't shaded.
- Not done from step 2: a world's picture sliding round as it turns (only home's city lights turn); the far worlds'
  own sky from their surface (step 4).
- Since home's lit half faces the still sun, the high sky's top (where you come out) sits on the line between day and
  night whatever home's hour; home's own sky is unchanged.

### Built (2026-12-08, Andy: "start": T4 and T5)
- **Fishing:** sea fish 0.85x at slack water to 1.3x mid-tide (`FishWaters.tide`, by `Solar.tideFlow`); king tide
  legends 1.5x. **Crab pots** to 1.8x on the flood. **Flotsam** washes up on sand or gravel at the water's edge at the
  top of a spring high water (`Flotsam.washUp`). **Drowned** 1.5x on a high tide at night, 2.5x at a king tide
  (`DrownedTideMixin`). **Boats** (and swimmers, mobs, items): the tidal stream along the shore within 16 blocks of land
  (`water/TideStream`).
- **Kingdoms:** Tideborn +10% blows in sea water on spring tides, +20% at a king tide; the moon drawn 7% bigger or
  smaller by its distance; the Super Blood Moon only on a near full moon (three times as likely then).
- **T5:** a tide mark on Darktide's Flow chip; a tide table on the fisherman's screen (next high water, spring or neap,
  days to the next king tide). The almanac and the Tideborn elders' tide tables came with Solar day 8 (below) (the plan offered "the
  almanac or a fisherman's talk").

### Built (Solar day 6, #3011: step 3, one layout, Cinder the evening star)
- **One layout** in `core/Solar` ("the system"): each far world's place on home's sky (`Solar.SKY`), the Black Reef's and
  Solmere's bearings, and the star map's orbits (`Solar.mapPlace`). Home's night lights, the telescope hunt, deep space
  (`SpaceFlight.planet`) and the star map all read it, so a world's light, its deep-space place and its map place stand
  the same way from home (checked by a script: every map bearing from home equals its sky right ascension).
- **Cinder is the evening star**, 30 degrees east of the sun: low in the west at dusk, setting about two hours after the sun.
- **Worlds turn in deep space** (`Solar.turned`, `Solar.spin`) at their own days; the Pale Moon faces home, the Verdant
  World its giant; home's picture holds still and only its city lights turn.

### Built (Solar day 7, #3033: step 4, the sky from each world)
- `ZFighterFarSkyMixin`: no game moon over the Pale Moon (home hangs there), Rustfall, Glacia or the ring; the sun at its
  true size per world (`Solar.sunSize`). Home over the Pale Moon and the giant over the Verdant World follow their own day.
- `ZFighterSunMoon`: Verdant sun strength and Warrior-born night strength count by each far world's own day under its open
  sky (the full-moon extra stays at home); stored sunlight (`ZFighterStoredSun`) in deep space's sun.

### Fixed (2026-12-24): far worlds' turn kept in step with their ground
Deep space turned Rustfall, Glacia and Solmere by home's clock, though their ground goes by its own clock (sleeping
there moves it on), so the two drifted apart. `Solar.ownClock` reads each world's own clock (the clocks are kept for the
whole server and sent to every player), and the painted pictures and the real land in deep space turn by it.

### Built (2026-12-09, Solar day 8: T6 and the tide tables)
Andy's picks (pick page, 2026-12-09): the sea moves up and down a block, two up at a king tide; any natural shore; no
margin from builds; 48 blocks round each player; home only; `/tides on|off`; lag measured in the cloud, then on the Deck;
the almanac's short table; Tideborn elders hand out a written tide table, once a day, not to anyone they hold a grudge against.
- **The sea moves** (`water/SeaTides`, off by default, `/tides on|off`): the shore's water follows `Solar.homeTide` by
  eighths of a block (flowing water, held still by `SeaTidesFluidMixin`); over the sea within 12 blocks of land (full for
  4, fading out), and onto low natural ground joined to it, up to 24 blocks in. Only empty air or its own water is ever
  changed. Surveys run 12 rows a tick; at most 32 blocks change a tick. `/tides lag` and `/tides bench <x> <z> <s>` measure it.
- **Cloud lag (2026-12-09)**: dev server, Powers + its required mods, no players, a generated beach (-1040, 912; 4,767
  shore cells). Two tides in 600 s (about 2.3x real speed): 0.20 ms a tick on average for the tides' work, worst tick
  9.6 ms (2.6 ms in the last minute), surveys 4.4 ms each spread over 9 ticks (5.3 ms worst step); 7,187 blocks changed
  in the last minute; whole server tick 0.93 ms. Afterwards every cell was back as made and no chunk was left forced.
  Before surveys were spread over ticks a single survey tick hit 28.5 ms. Not yet run on the Deck.
- **Tide tables** (Kingdoms `TideTables`, through `PowersCompat`): the almanac adds the next high water, springs or
  neaps, and the days to the next king tide. Tideborn elders' "Ask about the tides" gives a written Tide Table for 8 days.

### Build order when it's picked up
1. Step 1: a stretched day timeline per far world (data only), plus `Solar.dayFraction` for code that reads the time.
2. T1 + T2: the tide model (`Solar`) and Darktide reading it.
3. The Pale Moon's orbit in deep space, and its fixed sky light dropped.
4. Step 2: the sun and lit planets in deep space (the square sun and moon gone).
5. T4 (all five effects) and T5 (telling the tide).
6. Step 3 (one solar model for the star map, the deep-space sky and the night lights), Cinder as the evening star.
7. Step 4 (the sky from each world).
8. T6 behind a setting, off by default; measure the lag before anyone turns it on.
9. Later, Andy's call: the other worlds on their orbits (A3).

Steps 1 to 8 are built (all merged). Step 9 is next (Andy, 2026-12-24: "Leftovers, then orbits").

### Built (2026-12-24, step 9: the worlds on their orbits)
Andy's picks (through the app): sun at the middle, ten times real speed, real distance and fuel, still things still
against the sun.
- Deep space is the star map laid out round the sun (`Solar.SCALE` 30 blocks a pixel): home, Cinder, Rustfall, Glacia and
  the giant go round at Kepler speeds from the 84-day year, ten times faster (`Solar.YEAR` 8.4 home days; Cinder 3.6,
  Rustfall 13.8, Glacia 19.3, the giant 24.5). Each starts at clock 0 where home saw it at its old right ascension.
- The sun is a place at deep space's middle (`SpaceFlight.SUN`): drawn at its true place and size, lighting every world from
  there; it burns within 360 blocks and throws back within 160; pods steer round it.
- Sky lights, the telescope and the hint follow `Solar.skyRa`; Cinder alternates evening and morning star (synodic 6.2 days,
  never past 34.4 degrees from the sun).
- Fuel: the old cost times the distance now over the mean distance (`Solar.meanFromHome`), 1 to a full tank.
- Pod crossings aim at where the world will be after a cruise.
- Checked by a script; not played. Home's year no longer matches the Seasons year (8.4 days against 84).

---

## Lore placement

**Days on the far worlds** (new) (Claude's placement for Andy's solar-day ask, 2026-12-06; for Andy to approve; extends
"The star map"). Every world turns under the same sun, and none of them keeps home's hours. The Pale Moon keeps one
face to home, so its day is as long as its month: days of hard white light on the dust, then days of black, with home
hanging in the one place in its sky the whole time, waxing and waning. The Verdant World keeps one face to the blue
giant in the same way, and its days and nights are long, so the Verdant drink the sun while it is up. Small Rustfall
and Glacia spin quickly: a traveller sees the sun cross their skies several times between one meal at home and the
next. Cinder's caves and the Maw's wreck never see a day at all. Pod crews set their watches by home and are wrong
everywhere else.

**The Pale Moon's pull** (new) (Claude's placement for Andy's tide ask, 2026-12-06; for Andy to approve; extends
"The star map"). The moon over home is the Pale Moon, and the sea answers it. The water climbs the beaches twice a day,
once with the moon overhead and once with it underfoot, and pulls back between. At new and full moon the sun pulls with
it and the tides run wide; at the half moons they barely stir. The moon does not keep one distance: when it swings near,
it hangs big in the sky, and if that falls on a new or full moon the sea comes higher and runs harder than at any other
time. Fishers call those the king tides. The Darktide feel the sea's turn in their own water, and the Tideborn keep
tables of it. On the Verdant World the giant's pull never moves, so its sea stands high and does not turn.
