# Evenfall picks plan: the sea of clouds, the long fall, and place films

Draft for Andy (2026-11-30). **Andy answered the same day: the answers, the whale fight from Duskreach and the four
patches are in "Andy's answers and the patches" at the end, which overrides the roadmap and recommendations above.**

## Where the ideas come from, and the licence

- Source: "Dimension A" on visbuilds.com (`https://visbuilds.com/v/real-minecraft-dimension/`), a Fabric 26.3 mod
  called **Evenfall** (`evenfall-1.0.0.jar`, SHA-256 `6b62ac5c...fdf0c0`, checked on download).
- **The licence is not CC0 as far as the jar shows.** Its `fabric.mod.json` says `"license": "All-Rights-Reserved"`,
  and the page names no licence. Until Andy shows a CC0 grant, we take **ideas only**: our own code, names and art,
  as with Bits and Balance (`docs/CloudsBits-Plan.md`). Nothing below needs their code. Our film and cloud systems
  already do most of the work.
- What Evenfall does, from the jar's class and shader listing (read for ideas, nothing copied):
  - **Cloud sea:** drawn in its sky shader (`SkyPass`, `shaders/include/cloudsea.glsl`), not with blocks. A 256x256
    tiling height map of blocky cloud columns, stepped 4 blocks high and heaped unevenly, with smooth troughs between.
    The ray walks the map's cells, and further out the average surface stands in. The low sun lights the sunward
    shoulders of the heaps, the shade takes the cool of the far sky, and a glitter path runs on the crests towards the
    sun. That's why it reaches the horizon in the gif.
  - **The fall:** `server/Watch` notes a player off the edge with open air below. Under a set height the cloud
    "catches" them (a sound and a screen effect), and they are put back on their last safe ground. The client adds
    camera sway and FOV while you fall (`CameraControl.falling`). It has no real slow-falling effect. The fall is
    long and is ended by the catch.
  - **Cutscenes:** `client/fx/Cutscene` plays fixed camera shots (`WAKE`, `DEATH`, `ENDING`) with letterbox bars.
    Ours (`BossIntroClient`, `LoreFilmClient`) already go further.
  - Not taken: the whale (Andy: clipping issues), the dimension (Andy: it can't be one, and "no new dimensions" holds),
    its quest, mobs and blocks.

---

## 1. Examine, place it, then plan

**The problem, in Andy's words.** "I like the cloud layer and slow falling. I'd also like a scene introduction like
the gif, for every area and POI that gets logged in your journal." "It cannot be a new dimension." The gif is a slow
aerial drift past a floating island at sunset: a sea of cloud to the horizon, warm haze and light through the mist.

**Who it's for.**
- Cloud layer and fall: anyone who reaches the sky. That's the Aether and the Cloud Sea (act two of the Retaking, "The
  Old Stones"), or any player on a high peak if Q2 goes that way.
- Place films: every player, from their first day. The first village they walk into gets one.

**Where it lives in the lore.**
- The cloud layer is already canon: *"**The Cloud Sea.** Between the world's own clouds and the Aether's islands lies
  a great depth of empty sky, and near the top of it lies one bank of cloud from horizon to horizon: the
  **overcast**."* (Lore.md, "The sky: the Aether and the remnants"). It says *"from horizon to horizon"*, but
  our block overcast stops at the render distance. Evenfall's far cloud sea would make that line true on screen.
- The fall is canon too: *"To the sky folk the overcast is the floor of the world, and whoever slips off an island's
  edge is most often found sitting on it."* Evenfall's long fall ending in a soft catch is that line acted out.
- Place films sit beside *"**First sight of the great ones**"* (the boss intros): *"shown as a short wordless film ...
  Nothing is named or explained on screen."* A place film is the same idea for places, so the same rule should hold
  unless Andy says otherwise (Q4).
- Placement for Andy to approve (also appended to Lore.md as `(new)`):

> **What the traveller writes first** (new) (Claude's placement for the Evenfall picks, 2026-11-30). Everyone who keeps
> a journal knows the pause before the first line: you stop at the edge of a new place and take it all in, the roofs
> and the smoke, the shape of the ruin against the sky, before you go down into it. The cartographers teach it as a
> rule: look first, write after. In the sky the sky folk say the same of the overcast. Seen from an island's
> edge at evening, it is a sea of cloud with no far shore, burning gold where the sun goes down into it. Whoever
> steps off that edge falls a long way through empty air, slowly, the way a leaf falls. The overcast takes them in
> softly, like a hand.

  (Lore.md names no cartographers' guild, so "the cartographers" is left as a trade, not a body.)

**What we have to build with** (codemap first, then the classes):
- `aether/cloudsea/CloudSea` (Powers): the Cloud Sea band in a stacked One Dimension world (`compat/Stacked`,
  `compat/OneDimensionDefaults`). The overcast sits at band height 166-202, made of `CloudbankBlock`. It's soft, so
  `AercloudBlock` already slows you, cushions your landing and never hurts you.
- `client/aether/AetherVeil` (Powers): hides the Cloud Sea and the Aether from below. `CloudSeaWind`: a gust and a
  steady wind while you're in the Cloud Sea.
- `client/disasters/CloudDecks` + `CloudRendererMixin` (Kingdoms): our own layered clouds, drawn in the Overworld
  sky at 150/188/236 (`DECK_HEIGHT`). They use `SkiesClient#glow` for warm dusk colour. Cirrus and CloudDecks keep
  vanilla's cloud sheet off.
- `JournalLog` (Kingdoms): logs structures you walk into (`structures` → `note`, kept in `PLACES`, deduplicated by
  kind within `SAME_PLACE` = 160 blocks). **It skips every `jaymoskingdoms:` structure** (`JournalLog.java:121`). That
  leaves out our own ruins, tombs, lairs and nests (19 structure files), not only settlements. Settlements are on the
  map page (`Journal.Place`).
- `films/BossIntros` + `client/films/BossIntroClient` (Kingdoms): first-sight films, once each, marked seen only when
  the client says the film began. They give no harm while playing, can be skipped, and have bars, a hidden HUD, wall
  margins, `SceneMusic` and the 180-degree and thirds rules. **Almost everything a place film needs is in here.**
- `FilmNightMixin` (sets the hour this game draws during a film), `FilmPlainFovMixin`, `FilmNoFiltersMixin`,
  `FilmHidesViewerMixin`, `ClashInputMixin` (keys locked): the film rules Andy already set.

**Living things:** none. Nothing alive is added, so the three rules don't apply.

**Obstacles.**
- A sky-shader cloud sea means a custom render pass in 26.3. Evenfall uses a GPU texture and its own pipelines
  (`EPipelines`, `SkyPass`). Shaderpacks (Iris) and Cirrus may fight it. **Check the 26.3 render API with the
  `minecraft-26-3-api` skill before building.**
- Flying the camera over a place needs those chunks drawn. A wide high shot past the render distance shows holes.
  Keep every shot within the player's loaded radius and the client's view distance.
- The camera can clip through terrain and leaves. That was Andy's complaint about the whale. Every camera point
  gets the `WALL_MARGIN` check `BossIntroClient` already does, plus a sweep along the path.
- How often it plays: if every logged structure gets a film, villages and ruins come every few minutes. See the
  sceptic below.

### Roadmap (by what players notice most)

1. **Place films** (Kingdoms). *Simplest first step:* when `JournalLog.note` writes a **new** place, the server sends
   that player a `PlaceIntro` packet (structure id, the structure's bounding box centre and size). The client plays an
   8-10 second establishing shot. It starts high and wide on the far side of the place, drifts slowly round it, then
   settles behind the player's shoulder looking in, all on one side of the line, with bars, no HUD and music. Skip,
   no-harm and "only when safe" work as in `BossIntros`. *Check:* build; `/kingdom placeintro` replays the nearest
   one; a journal entry is written once and the film is offered once.
2. **The long fall** (Powers). Off an Aether island's edge (or anywhere in the Cloud Sea band) with nothing under you
   for `DRIFT_DEPTH` blocks, your fall eases to a slow drift: speed capped like Slow Falling, no effect icon, the wind
   rising, the camera swaying gently. The overcast catches you as it already does. Outside a stacked world (the Aether
   as its own dimension), falling below the islands' floor brings you back up to your last safe ground the way
   Evenfall does, never into the void. *Check:* build; walk off an island in a stacked test world and land unhurt on
   the overcast.
3. **The cloud sea to the horizon** (Powers client). Past the block overcast's edge, a far cloud floor at the
   overcast's height. It's drawn like Evenfall's: heaped, lit warm on the sunward side at dawn and dusk, cool in the
   shade, with a faint glitter path. It's drawn only while `AetherVeil` says you're over the overcast, so it's never a
   ceiling seen from below. *Check:* build; screenshots at noon and dusk from an island (Andy to look).
4. **Golden hour for place films** (optional, Q3). During a place film this game draws the sky at early evening, as
   `FilmNightMixin` does for night films, so every establishing shot has the gif's light.
5. **Our own ruins in the journal.** `JournalLog` logs `jaymoskingdoms:` structures that aren't settlements (ruins,
   tombs, nests, lairs), so they get films too. Settlements get theirs the first time you enter their land.

---

## 2. The sceptic

**Assumptions that might be wrong.**
- "CC0": the jar says All Rights Reserved. If Andy has a grant from the author, the cloud shader could be adapted
  rather than rewritten, but nothing here depends on it.
- "Slow falling" might mean the potion effect, or Evenfall's long fall ended by a catch. The plan takes the second,
  with a drift. Q1.
- "Cloud layer" might mean the Aether's Cloud Sea (which we have), or a sea of cloud seen from high peaks in the
  Overworld. Q2.
- "Every area and POI logged in your journal": today the journal logs only structures (not ours) and the map's
  settlements. It has no "areas" (regions, biomes, the Cloud Sea, the highlands). Q5.

**Clashes.**
- *Boss intros, "Nothing is named or explained on screen."* A place film that writes the place's name breaks that
  pattern. The journal does write it, so a title in the journal's hand is a choice for Andy, not a given. Q4.
- *"No new dimensions"* (Decisions 2026-11-13; the Cloud Sea is the one exception). The plan adds none. The cloud sea
  is drawn over the band we already have, and the fall works in it.
- *The overcast is meant to hide the Aether from below* (`AetherVeil`, Andy 0.20.52). The far cloud floor must never
  show from under the overcast or from the ground. It's drawn only above the overcast.
- *CloudDecks / Cirrus:* both already replace vanilla's clouds in the Overworld. A third cloud drawer in the
  Overworld (Q2 option B) would have to be part of `CloudDecks`, not beside it.

**Risks.**
- **Film fatigue.** Up to 64 places are logged, and every village and ruin counts. A 10-second film each time is too
  much. Recommended: the full film for the first of each **kind** (first plains village, first desert temple), and a
  2-3 second shot without bars for each later one, or none (Q6).
- **Multiplayer:** a player frozen in a film with others about. `BossIntros` already gives no harm while it plays and
  ends the film on a hit. New here: a place film waits while hostiles are near, or while a boss bar is up.
- **Lag:** the film is one packet per new place. The cloud floor is one more pass in the sky, cheap if it's a mesh or
  a single shader pass. It's off in `CloudDecks`' low-end mode.
- **Mod clash:** a structure that is all underground (a stronghold, an ancient city) makes a poor flyover. Underground
  or covered places get a short shot of the way in, not an aerial one.

**Missed chances.**
- `SceneMusic` already gives films music. Each place kind can have its own track (Q7).
- The journal's map page (`XaeroJournalMinimap`) could show a "seen" mark for places with a film.
- `CloudSeaWind` already marks crossing into the Cloud Sea. The fall can build on its sound loop.

**Questions for Andy:** at the end.

---

## 3. Keep what works

Already there and staying:
- `CloudbankBlock` / `AercloudBlock`: soft cloud, slow sink inside, no hurt on landing. The catch is already right.
- `AetherVeil`: what is hidden from where. The cloud floor reads its heights and doesn't replace it.
- `BossIntros` / `BossIntroClient`: once-per-kind, seen only when begun, no harm, skip, bars, HUD hidden, music.
- `JournalLog.note`'s deduplication and the `PLACES` list. The film hooks onto the moment a new line is written.
- The film rules: 180 degrees, thirds, no FOV changes, no filters, keys locked.

What holds it back:
- `JournalLog` skips our own structures, so half the POIs a player meets can't get a film.
- The overcast is blocks, so it ends at the render distance instead of the horizon.
- The fall from an island is a plain vanilla fall until you hit the cloud.

Focused changes, in order:
1. New `films/PlaceIntros` (main) beside `BossIntros`, in its style: `SEEN` by kind, offer → begun → seen, protection.
   Called from `JournalLog.note` when a place is new.
2. New `client/films/PlaceIntroClient` beside `BossIntroClient`: the drift shot (three keyframes: wide-high,
   orbiting, then the shoulder), reusing its bars, HUD list, skip and wall margin. If the camera mixins need a new
   source, they read it the way `HandshakeCameraMixin` does.
3. `JournalLog.structures` (`JournalLog.java:121`): log our own non-settlement structures.
4. New `aether/cloudsea/SkyDrift` (Powers main): the capped fall in the band and the catch outside a stacked world.
   Client sway and sound in `client/aether/CloudSeaWind`.
5. New `client/aether/CloudFloor` (Powers client): the far cloud floor, shown only when `AetherVeil` says you're
   above the overcast.

---

## 4. Decide like a specialist

**A. How to draw the cloud sea to the horizon.**
- (a) A sky-shader ray march over a height map, as Evenfall does. It looks best and is endless, but it's a custom
  pipeline and the most likely to break with Iris or a Minecraft update.
- (b) A far ring mesh (heaped quads, vertex-lit with the sun's colour) drawn after the sky, in the `CloudDecks`
  style. That costs less, we know the pattern, and it holds up with shaderpacks, but up close it's flatter.
- **Recommend (b) first**, (a) only if (b) doesn't look like the gif. The block overcast covers the near ground
  anyway, so the far floor is only ever seen from a distance.
- Changes the pick: Andy saying the look must match the gif exactly, or that he plays with Iris shaders on.

**B. What "slow falling" is.**
- (a) Give the Slow Falling effect after N blocks of fall in the sky. That's simple, but it shows an icon and milk
  clears it.
- (b) A drift: cap the fall speed in the sky band with no effect, plus wind and sway. It feels like the gif and the
  lore line ("slowly, the way a leaf falls").
- (c) Evenfall's: a fast long fall, caught and put back on safe ground.
- **Recommend (b)**, with (c) only as the safety net in an Aether that isn't stacked.

**C. How often place films play.**
- (a) Every logged place. Most faithful to "every", but tiring.
- (b) The first of each kind gets the full film, later ones a short shot.
- (c) The first of each kind only.
- **Recommend (b).** It keeps "every" without making it a chore.

**D. Where films trigger for settlements.**
- (a) Entering a settlement's land the first time. (b) When it's first written on the map page (at 3000 blocks, too
  far for a film). **Recommend (a).**

---

## Questions for Andy

1. **Slow falling:** a gentle drift once you're falling in the sky, with no potion icon (recommended), or the real
   Slow Falling effect?
2. **Cloud layer:** the Aether's Cloud Sea made endless and sunset-lit (recommended), or also a sea of cloud below the
   high peaks at dawn in the Overworld (a real thing, cloud inversions), or both?
3. **Light:** should every place film be shown at golden hour, whatever the time (recommended, as in the gif), or at
   the real time?
4. **Name on screen:** show the place's name at the end of the film in the journal's handwriting (recommended, since
   the journal writes it anyway), or keep it wordless like the boss intros?
5. **"Areas":** which count? Settlements, plus our own ruins and the sky (the Cloud Sea, the Aether's four
   highlands) (recommended)? Or biomes too?
6. **How often:** the full film for the first of each kind and a short shot for repeats (recommended), every place in
   full, or the first of each kind only?
7. **Music:** a track per kind of place, or a random disc like the boss intros (recommended for now)?
8. **Licence:** the jar says All Rights Reserved. Do you have a CC0 grant from its author? If not, we build from
   ideas only (recommended, and nothing is lost).

---

## 5. Check of this draft

Against Andy's words: cloud layer (roadmap 3, Q2) ✓; slow falling (roadmap 2, Q1) ✓; not a new dimension ✓; no
whale ✓; a scene introduction like the gif (roadmap 1 and 4) ✓; for every area and POI logged in the journal (roadmap
1 and 5, with the gap in today's logging named, Q5/Q6) ✓.

**Confirmed** (seen):
- Evenfall's licence `All-Rights-Reserved` in its `fabric.mod.json`. Its classes `SkyPass`, `Cutscene`,
  `CameraControl`, `server/Watch` (catch and bring back at a set height), and the comments in its
  `shaders/include/cloudsea.glsl`. The jar's SHA-256 matches the page.
- `CloudSea.java` (overcast heights 166-202), `CloudbankBlock`, the soft-fall Javadoc in `AercloudBlock`,
  `AetherVeil`, `CloudSeaWind`, `OneDimensionDefaults` (the stack's order).
- `JournalLog.java`: the `structures` skip of our namespace, `MAX_PLACES` 64, `SAME_PLACE` 160.
- `BossIntros` / `BossIntroClient` constants and Javadoc. `FilmNightMixin` overrides the client clocks during lore
  films.
- `CloudDecks` `DECK_HEIGHT` {150, 188, 236}.
- Lore.md: "The Cloud Sea", "First sight of the great ones". Decisions.md 2026-11-13: the Cloud Sea is the one
  exception to "no new dimensions".

**Assumed or inferred:**
- That Evenfall has no true slow-fall: no `SLOW_FALLING` reference was found in the classes I searched, but I didn't
  read every method.
- That the gif is Evenfall's own footage (it matches its sunset cloud sea).
- That a mesh far floor can look close enough to the gif.

**Not checked:**
- The 26.3 render API for a sky pass (to do with the `minecraft-26-3-api` skill before building).
- How Iris shaderpacks or Cirrus would treat a new cloud floor.
- What falling below the Aether's floor does today in a world that isn't stacked.
- Nothing was built or played.

---

## Andy's answers and the patches (2026-11-30)

**Answers** (his words in quotes):
1. Slow falling: "drift no potion". Roadmap 2 as drafted, option B(b).
2. Cloud layer: "just the cloud sea, but the visual of endless clouds while looking down from the aether is what im
   after." Roadmap 3, and nothing in the Overworld.
3. Light: "real time". No golden-hour override (roadmap 4 is dropped).
4. Name: "yes it should appear in handwriting". The place's name is written at the end of the film in the journal's
   hand. (Unlike boss intros, which stay wordless.)
5. Areas: "anything that is entered in the 'places youve visted' area of the journal". That is exactly what
   `JournalLog.note` writes to `PLACES` (the "places" entry on the quests page). Nothing more, nothing less: roadmap 5
   (logging our own ruins) is **not** part of this ask.
6. How often: "first of each kind". One film per structure id. Later places of the same kind get nothing.
7. Music: "track per kind".
8. Licence: Andy rules that the author published both mods for everyone to use, and the "All rights reserved" lines
   in the jars are to be disregarded. **We use Duskreach's whale model and boss fight, with credit.** (Recorded in
   Decisions.md. The jars' own text still says All Rights Reserved: it's Andy's call and it's written down.)

### Patch 1: Place films (Kingdoms)
- New `films/PlaceIntros` (main) beside `BossIntros`, in its style. When `JournalLog.note` writes a new place whose
  structure id has no film yet (`SEEN` by structure id, kept through death), the player gets an offer with the id, the
  structure's bounding box (from the `StructureStart`) and its name. It's marked seen only when the client says the
  film began. No harm while it plays, a hit ends it. It waits while hostiles are near or a boss bar is up, then offers
  again. Ops: `/kingdom placeintro` replays the nearest place's film, `/kingdom placeintro reset` forgets them.
- New `client/films/PlaceIntroClient` beside `BossIntroClient`: one 8-10 s establishing drift. It starts high and wide
  on the far side of the box, swings slowly round on one side of the line, and settles behind the player's shoulder
  looking in. Bars, the HUD list, skip, `WALL_MARGIN` and a sweep along the path keep it out of terrain. Every point
  stays inside the client's view distance. A covered or underground place (most of its box below the surface) gets a
  low push-in on its entrance instead of the aerial shot. The light is the real time of day.
- **The name in handwriting:** as the bars start to go, the place's name is written on, letter by letter, low on the
  third, in the journal's ink colour (`ScrapScreen.INK`, 0x2B1A0C, lightened to read on the picture). **We have no
  handwriting font:** the journal and the scrap draw the game's own font in ink (`ScrapScreen.java:58`). The only
  custom fonts are Kitchen's `pips` and the illager glyphs (`IllagerTongue.GLYPHS`, the game's `alt`). So this
  patch adds a bitmap font `jaymoskingdoms:hand` (a `font/hand.json` provider). It's drawn by our own tool, or made
  from a font under the OFL, credited. The journal's own pages may switch to it later (ask Andy, not in this patch).
- **A track per kind:** `PlaceIntroClient` asks `SceneMusic` for the kind's own track. Map structure ids (or tags) to
  the game's own soundtrack in `sounds.json` (as `scene_music.aerwhale` points at Featherfall: nothing copied).
  Any kind not in the map falls back to the music of the biome the place stands in, never a random disc. That still
  gives each kind its own sound. The map is a data file a pack can extend.
- Check: build; codemap; `/kingdom placeintro` on a village; seen once per kind.

### Patch 2: The drift (Powers)
- New `aether/cloudsea/SkyDrift`. In the Aether and Cloud Sea bands of a stacked world (and in `jaymospowers:aether`
  as a dimension of its own), a player falling with open air under them for `DRIFT_DEPTH` blocks has their fall speed
  eased down to a cap like Slow Falling's. No effect and no icon. Fall distance is reset so the landing never hurts.
  Elytra, flight powers, riding and the Wind power's own flight are left alone.
- Client: `CloudSeaWind` gets a rising wind and a slow camera sway while you drift (no FOV change, Andy's film rule
  applies to play too).
- Safety net: in the Aether as its own dimension, falling under the islands' floor puts you back on your last safe
  ground, with "caught by the clouds" told without words (a soft sound and a white fade). That's Duskreach's
  `FallRescue` idea. In a stacked world the overcast catches you as now.
- Check: build; walk off an island in a stacked test world.

### Patch 3: Endless clouds from the Aether (Powers client)
- New `client/aether/CloudFloor`. Past the block overcast's edge, a far floor of heaped cloud at the overcast's
  height, out to the horizon. It's lit by the sun's real colour (white at noon, gold at sunset, blue-grey at night)
  and drawn only while `AetherVeil` says the camera is above the overcast. **Option (b) first** (a mesh in the
  `CloudDecks` style). If it doesn't read like the gif, port Duskreach's sky pass (`DuskSkyRenderer`,
  `DuskPipelines`) under Andy's licence ruling, with credit. Check every 26.3 render call with the
  `minecraft-26-3-api` skill. Off in low-end mode. Leave room for shaderpacks.
- Check: build; screenshots from an island at noon and at dusk for Andy.

### Patch 4: Halcyon and Malgrin, from Duskreach (Powers, the Aether)
What Duskreach has (from its jar, `duskreach-1.0.0.jar`, SHA-256 `30b86e46...564d`). It ships compiled only, so the
code has to be decompiled (Vineflower) and re-homed:
- `entity/SkyWhale`: a 50-block whale (`WhaleBody.LENGTH`). Modes: wander, called, docked, boss, freed. Moves: roll
  and dive. Its shape is worked out in code (`WhaleBody`: half-height, half-width and back-top along its length).
  `WhaleDeck` adds the back as collision shapes through an `EntityMixin`, so players walk on it and are carried.
- `client/render/voxel/WhaleModel` (+ `VoxelMesh`, `Mats`): the whale built as a voxel mesh in code (body, two fins,
  flukes, saddle). `MalgrinModel` is the same for the parasite.
- `entity/Malgrin` (300 HP): the Many-Eyed, a parasite rooted in the whale's back. Phases: dormant, reveal, **the
  eyes** (strike the glowing eyes), **the whale fights** (it rolls and dives, crouch to grip), **the crown** (the
  great eye opens for a moment, crystal rain, spawned young), then dying. Attacks: slam, bolt (`CrystalShard`), spawn,
  rain, command (makes the whale roll).
- `boss/WhaleDirector`: the bell (`WhaleBellBlock`, rung with a glimmer heart) calls the whale, the fight is staged,
  and once freed the whale answers the **whalesong horn** and can be ridden ("look to steer, forward to swim, jump
  to climb, sprint to soar").
- `client/Cutscenes`: films for the reveal, the victory, the ending and the arrival. Sounds: whale song, groans,
  freed, whoosh, the bell, and a boss track (`music/duskreach/boss1.ogg`).

How it goes into ours:
- Package `com.jaymospowers.aether.halcyon` (main) and `client/aether/halcyon` (client). Our ids and our lang. The
  sounds and the boss track are carried over under Andy's ruling, credited in `docs/licenses/` and the change note.
- **Where:** the Aether's open sky, never the Cloud Sea ("Nothing lives in the Cloud Sea but the steam towns"). The
  fight runs over the overcast, so whoever is thrown off **drifts down (patch 2) and is caught**, and the fight goes
  on when they climb back. That's Duskreach's "Back for more?".
- **The bell:** in each sky town's plaza (Lore.md: "a bell on a paved plaza"), not a new block in the wild. What it
  takes to ring for the whale: Q-W2.
- **The films** go through our own film system, not Duskreach's `Cutscenes`. Halcyon's first sight is a boss intro
  (`BossIntros.GREAT` tag). Malgrin's reveal and the victory follow Andy's rules (bars, 180 degrees, thirds, no FOV,
  music fading with the bars).
- **Clipping (Andy's complaint about Evenfall's whale):** before anything else, check Duskreach's deck in multiplayer
  on the Deck server. A player standing on the back while it rolls must stay on it and never sink in. If it fails,
  fix the deck shapes, don't ship it.
- A boss bar, as our other Aether bosses have. It drops what Andy picks (Q-W4).
- Check: build; codemap; `/summon` the whale in a test world; fight it through once.

**Questions for Andy (the whale):**
- Q-W1: Halcyon and Malgrin keep their names (recommended), or ours?
- Q-W2: what rings the bell for the whale: an Aether item (Duskreach's "glimmer heart" has no match in our Aether.
  The nearest are a zanite gemstone or gravitite), or a Sky Crown shard (recommended if Malgrin is tied to the crown, see Q-W3)?
- Q-W3: Malgrin says "I was a crown before I was a crawler". Tie it to the Sky Crown that broke when the remnants fell
  (a seventh piece that took root in the oldest whale), or leave it untold (recommended: lore is found, not stated)?
- Q-W4: Malgrin talks all through the fight (taunts, lines at each phase). Keep the lines, rewritten in our voice by
  Quill (recommended), or make it wordless like our boss intros?
- Q-W5: once freed, can every player who took part ride Halcyon with the horn, or only the one who freed it?

### Lore placement for the whale (also appended to Lore.md as (new))

> **The oldest whale** (new) (Claude's placement for Duskreach's sky whale, 2026-11-30; for Andy to approve). Among the
> aerwhales one is older than the sky villages, longer than three of the others nose to tail, and slow. The sky folk
> call her **Halcyon**. The sky whalers will not throw at her. Something has taken root in her back, a knot of grey
> hide and many eyes, and where it is rooted she does not go where she likes. The sky towns' bells were hung, the
> old folk say, to call her down while she still came for them. Anyone who has stood on her back over the overcast
> says the thing in it talks, and that it calls itself **Malgrin**.

### Andy's whale answers (2026-12-01)
- Q-W1: keep the names Halcyon and Malgrin.
- Q-W2: **gravitite** rings the sky-town bell for the whale.
- Q-W3: left untold. Malgrin's crown line stays, but nothing ties it to the Sky Crown.
- Q-W4: keep Malgrin's lines, rewritten in our voice by Quill.
- Q-W5: once freed, everyone who took part can ride Halcyon with the horn ("if they shouldnt be there, the players can handle it. with force.").
- Both lore placements ("What the traveller writes first", "The oldest whale") approved.
