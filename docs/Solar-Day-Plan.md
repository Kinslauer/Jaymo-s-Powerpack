# Real day and night on every world, from the solar system

Andy (2026-12-06): "Can there be realistic day and night depending on where the sun is now that we have a solar system?
Or would that have to be a shader trick?" Then, with a clip of flying out to deep space: "yes draft it, and we added a
realistic space for flight and other outer world travel, so the rotation can be scaled off that realistically".

The clip (14 s, frames read at 2 a second): flying up and out ("Leaving Home", "LEFT HOME"), home round and textured
behind ("here we are ... my planets round, much better"), hovering in deep space ("HOME 110 m, keep flying in to land")
with a glowing square sun beside the player, and "let's see now if we can go to a neighboring area in space".

Status: plan only. Nothing is built. Questions for Andy are at the end.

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

## Questions for Andy

1. **How real should deep space be?** A1 home-centred with the sun circling (keeps flying up with home below you), A2
   sun fixed and home spinning (you come out sideways at dusk), or A3 worlds moving on their orbits like the star map.
   *Recommended: A1 now, A3 later if you want the worlds to move.*
2. **Rustfall's and Glacia's days:** scaled by size (about 6-minute days), the same as home (20 minutes), or picked
   (say 30 and 40)? *Recommended: by size, and we change it if it feels twitchy.*
3. **The Verdant World keeps one face to the giant, so its day is long:** 46-minute day, 46-minute night (giant as
   dense as home), or 92/92 (a light gas giant)? *Recommended: 46/46.*
4. **Is the Pale Moon the moon in home's sky?** If yes, its day lasts 8 home days and matches the moon's phases.
   *Recommended: yes.*
5. **Cinder "nearest the sun"** but its light is up at midnight, which can't happen. Make it the evening star, low in
   the west after sunset, or drop the line? *Recommended: evening star.*
6. **Sleeping on a far world:** keep it skipping home's time (as now), or give each world its own clock?
   *Recommended: as now for the first step.*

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
