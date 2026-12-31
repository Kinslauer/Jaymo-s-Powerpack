# Craft guide: looks, places, feel, sound and speed

Andy (2026-12-13), after sharing a long list of Unreal Engine rendering, world-building and performance terms:
"Incorporate whatever is applicable to our future work." This page keeps only what a Fabric modpack can act on, turned
into rules for this pack. Read it before planning or building anything players look at, walk through, feel or hear,
and before anything that runs every frame or every tick. The short versions load by themselves as
`.claude/rules/worldbuilding.md` and `.claude/rules/performance.md`.

**What we own and what we don't.** Minecraft's renderer, Sodium and Iris own how the frame is drawn; Complementary
Unbound (shipped unchanged, settings never touched, its licence) owns shader lighting, shadows, reflections, water and
post effects when shaders are on. We own blocks, models, textures, particles, structures, worldgen data, mobs,
animation, camera and sound, plus whatever our own mixins draw. **New installs start in low-end mode with shaders off
and the vanilla look** (`client/NewPlayerDefaults`, `client/LowEndMode`), so everything has to read well with
shaders off first; a shader pack only adds to it.

## Lighting

- **Light is gameplay.** Block light decides where monsters spawn, so every lit or dark area in a build is a choice:
  a guarded hall is lit, a crypt meant to spawn its dead is not. Check a structure's interior for dark pockets that
  would spawn mobs you didn't plan for ("light leaking" in our terms).
- **Practical, motivated lights only.** Light comes from things that would really be there: lanterns, torches,
  campfires, braziers, candles, windows, glowing ore or magma. No hidden glowstone under carpet or light blocks in
  walls. Kingdoms' lanterns and torches burn down (`Lanterns`), so a place people live in has a reason to be lit.
- **Warm and cold.** Use warm sources (fire, lanterns) where people live and cold ones (soul fire, sea lanterns, glow
  lichen, amethyst) for the uncanny, so the light source tells you which is which.
- **Glow on mobs and items** is an emissive layer drawn at full brightness (eyes, veins, ki), black texels adding
  nothing. Use it for a few readable spots, never a whole body.
- **Held light** is LambDynamicLights (and Illuminated's flashlight cone): a new held or thrown light source registers
  with it instead of placing light blocks.
- **Time of day** belongs to vanilla and `kingdoms/.../disasters/SkiesClient` (glow, mist, cloud decks). A scene that
  needs a mood picks its hour or weather; it doesn't fake light.
- **Handled for us:** global illumination, shadows of every kind, ambient occlusion beyond vanilla's smooth lighting,
  sky light and light units. Don't build systems for them.

## Materials and textures

- The Reason look (`docs/Vanilla-Style.md`) is the material system: 16px, top-left light, vanilla's own ramps,
  no black outlines. That is our "PBR": a material reads from its ramp and pattern, not from maps.
- **No normal, specular or height maps** for our own art. Complementary uses resource-pack PBR maps where they exist;
  we don't ship them, so nothing may depend on them.
- **Wear, grime, moss and weathering** go into the build, not the texture: mossy, cracked and chiselled variants,
  coarse dirt and gravel at doorways, copper's oxidised stages, cobwebs in the abandoned. The same in our painted
  textures: a worn variant is its own texture, painted in the same ramp.
- **Anti-tiling** for big surfaces: mix two to four related blocks (stone, andesite, tuff, cobble) in a build's floor or
  wall instead of one block over a large area. Continuity gives connected textures only where a resource pack asks.
- **Decals** in Minecraft are blocks and block faces: banners, carpets, item frames, paintings, signs, blood stains
  (`client/blood/BloodSurfaces`, toned down by ruling), snow layers (Immersive Snow, `kitchen/season/SeasonalWeather`).
- **Atlases and mipmaps** are the game's. Keep texture sizes to the style rules so they pack and mip cleanly.

## Models and detail

Use [the OpenCV review workflow](../tools/model_qa/README.md) for all 3D modeling. Before edits, save
the approved reference or current model and set a round limit. Lock camera, lighting, resolution and
pose per view. For motion, sample the same key poses and transition times each round.

After each revision, inspect one or two combined sheets covering front, 45 degrees, side and back.
Check silhouettes, contour distances, heatmaps, enlarged details and, where available, depth and
part contacts. Fix problems in the source model. Keep the framing fixed. Record intended changes
and only advance once the target improves without unexplained regressions. Save two extra angles
under different lights for final review. Keep the run and notes outside the checkout.

- **Silhouette first.** A mob or landmark has to be known by its outline at 30 blocks in fog. Blockbench and GeckoLib
  models (`.claude/rules/geckolib-mobs.md`, `blockbench-animation.md`) keep detail in a few large forms (horns, crest,
  weapon, banner) rather than many small cubes.
- **Fewer cubes and bones, fewer draw costs.** Every cube is drawn for every entity every frame. Merge cubes that never
  move apart; keep bones to what animates.
- **Static things are block models, not block entity renderers.** A block entity renderer draws every frame for each
  block in view; a baked model costs nothing after meshing. Use a renderer only for what really moves (windsock,
  mill sails, a spinning part), and keep its work small.
- **Kitbashing and modular pieces** are how `tools/small_structures.py` and the jigsaw pools work: one grid or template
  per piece, reused across sites.
- **Handled for us:** level of detail far away (Distant Horizons draws far terrain, client-only, off in low-end mode),
  frustum and occlusion culling (Sodium; Entity Culling for entities and block entities; Cull Leaves), instancing,
  streaming, mipmapping.

## Atmosphere, weather and water

- **Fog sets distance and mood.** Our fog is `SkiesFogMixin` (mist, downpours) and `CalamityFogMixin` (sandstorms,
  blizzards). Use these, not a new fog, and keep new sky effects off in low-end mode (as `CloudDecks` and `FireSmoke`
  do through `CloudDecks.lowEnd()`).
- **Aerial perspective in builds:** big landmarks meant to be seen from afar are tall, simple and light against the sky
  or dark against it, so they still read through fog.
- **Weather is already layered:** Particle Rain, Cool Rain, Windy, Visuality, Weather Glass (rain, frost and breath on
  windows), Living Horizons (with some of its effects switched off, `client/LivingHorizonsPreset`) and the season clock (`ServerLevelWeatherMixin`). A new weather
  effect checks what these already draw first, so two mods don't draw the same thing.
- **Water flows and runs dry** (Flowing Fluids on server and clients; Dynamic Waters carves rivers). A fountain, moat
  or channel in a build needs a source that keeps it full, or it drains. Water looks come from Complementary and
  Living Horizons; don't add our own water shading.

## Plants and nature

- Interactive Foliage (and SWAY API) were removed from the pack for now (2026-12-30, after spark profile `743RGSZGrl`
  still had plant meshing at ~10% of every frame on Low). Don't add another plant sway system without profiling first.
- Ground scatter (rocks, twigs, fallen leaves) is worldgen features only: Andy had Living Horizons' ground bits removed
  ("the living horizons debris should be removed", `client/LivingHorizonsPreset`). New scatter goes through placed
  features with a modest count per chunk, after checking what other worldgen mods already put in that biome.
- Biome rules for structures are the `has_structure` biome tags: a build fits its biome's blocks and plants.

## Camera, post effects and feel

- **One shake system:** `core/Shakes` (server) and `client/ScreenShake` (in Kitchen's `pw` port too). Every new shake
  goes through it with a strength and a length. The camera kick backs off on armour (`combat/HitShare`).
- **Hit stop** is `HitStop` / `HitStopClient`; weight comes from `combat/HitWeight` (Andy's AAA polish tips,
  2026-12-02, after Sekiro and Monster Hunter). New weapons and powers use these, not their own pauses.
- **Input buffering** exists (`JumpBufferClient`). A new move that needs a press just before landing or recovering
  uses the same buffer window.
- **Anticipation, follow-through, squash and stretch, easing:** a strong move shows its wind-up before it lands and a
  settle after it. Use eased keyframes, never linear ones, for anything that hits.
- **Screen effects belong to a state** the player is in: low-health grey (`client/wounds/HurtGrey`), Grey sight
  (`DarkSightClient`). Bloom, flares, film grain and the like come from the shader pack when it's on. Cutscenes never
  change FOV (ruling).
- **Own sparks:** no sparks from the player's own attacks inside their own view; clash and metal sparks stay, the
  sweep arc stays (`combat/OwnSparks`).
- **Handled for us:** tone mapping, bloom, exposure, depth of field, anti-aliasing and upscaling (Complementary,
  Iris, the driver). Shoulder Surfing Reloaded owns the third-person camera.

## Animation and bodies

- Mob animation is GeckoLib keyframes; player poses use Player Animation Library (Better Combat swings, Kingdoms mob
  swings) and our own pose code (`EvadePose`, Kitchen's ragdolls).
- A player swing keyed in Blockbench goes through `tools/blockbench/player_swings.py` (PAL's rig, the held-item preview
  plugin, and the way in and out, with what Blockbench's export loses).
- Ragdolls are Kitchen's own physics (`ragdoll/physics/PhysicsWorld`), capped by `RagdollBudget` (game rule
  `GoreRules#RAGDOLL_CAP_RULE`). Anything new that simulates bodies or debris gets a cap like it, and settles and
  freezes its oldest pieces first.
- Secondary motion (capes, tails, hair, chains) is keyframed or a cheap spring on one or two bones, not a cloth sim.

## Effects and particles

- Magic and ki effects are the typed `MagicFx` set (`.claude/rules/magic-fx.md`); Kingdoms uses `Fx`. Clashes are
  `ClashFx`. Never recoloured redstone dust or firework flashes.
- **Count particles.** Every effect has a most-per-second number, fewer in low-end mode. A long-lived or looping effect
  uses fewer, larger particles over many small ones. Particle Core makes particles cheaper, but every one in view is
  still drawn.
- Debris and gibs (`corpse/Gibs`) and blast effects follow the same cap rule as ragdolls.

## Sound

- Reverb, echo and muffling are Sound Physics Remastered's; ambience is AmbientSounds 6; rain on surfaces is Cool Rain.
  Don't build our own reverb zones or occlusion.
- Adaptive music is `client/sound/MusicFilter` (low-pass shaped by the fight) and the war tracks only in real fights,
  fading about 8 s after the last blow (ruling, 2026-11-21).
- Footsteps others hear are Kingdoms' `Footsteps`. A new surface or creature that should be heard (or sneak) plugs in
  there.
- Andy records the voices himself (Google TTS tool, #1780), so new voice lines are his to make.
- Short retro cues (menu ticks, lock-ons, power alerts) are `core/RetroSounds`, made with jsfxr (Unlicense). A new
  menu's tick is `RetroSounds.WHEEL_TICK_RIG` (Andy, 2026-12-21: "B only for rig and future menus"). Chiptune stays
  out of Kingdoms and out of natural world sounds.

## World building: structures, roads and worldgen

See `.claude/rules/worldbuilding.md` for the working rules. In short:

- **Every place tells who built it, what happened and who's there now** (set dressing, environmental storytelling):
  the Decaying Kingdom's crimson obsidian floor, glowing and dripping fire, says who rules there before the Decaying
  King appears. Write the story in the structure's Java class or Lore.md, then show it with blocks, never with signs or chat
  (no discovery text, ruling).
- **Composition:** one clear point of interest per space (the throne, the altar, the boss arena), approached along
  leading lines: paths, rows of pillars, lit braziers, a river or a road pointing at it.
- **Value and colour:** the point of interest is the brightest or most contrasting thing in view; the rest stays in a
  narrow palette of three to five related blocks. Each region or culture keeps its palette (colour scripting).
- **Scale reference:** doors, stairs, beds, fences and NPCs show how big a thing is. A giant's hall has a man-sized door
  beside the giant one.
- **Clutter with a purpose:** props say what happened (overturned chairs, ash, bones, a cold forge). Make them blocks
  where you can: armour stands, item frames and display entities are entities, and each one is drawn and saved.
- **Procedural generation:** jigsaw pools and our own generators (`tools/small_structures.py`,
  `tools/gen_aether_structures.py`) make variants from one design, so a site doesn't repeat exactly. Roads are Moog's
  Paths (with Kingdoms' `moogs_paths` data), Country Roads and King's Roads (`CountryRoadsLink`); new roads join those
  networks instead of starting another.

## Performance

See `.claude/rules/performance.md` for the working rules. The budget: a frame at 60 fps is about 16.7 ms on a player's
PC, and the server (Andy's Steam Deck) has 50 ms per tick for everything at 20 TPS. Plants, particles, entities, block
entities, translucent layers and memory are where this pack has lost frames. Measure with spark before and after.

## Doesn't carry over

Minecraft's renderer, Sodium, Iris and the shader pack own these, and the pack can't change them: hardware ray and path
tracing and denoising, every global-illumination method, shadow maps and their filtering, screen-space effects,
virtual geometry and textures, GPU-driven and clustered rendering, the many-light samplers, PSO precaching (our part,
warming shaders on the title screen, is `client/Warmup`), variable rate shading, bindless rendering, render graphs,
async compute, temporal upscalers, frame generation, physical camera settings, FFT oceans and Unreal's world-partition,
data-layer, level-instance, landscape and spline tools.
