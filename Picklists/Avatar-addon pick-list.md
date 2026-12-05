---
type: picklist
source: Avatar Addon (GlitchyTurtle, Bedrock) — models, particle effects, animations and moves
url: https://www.curseforge.com/minecraft-bedrock/addons/avatar-addon-vanilla-addon-1 · https://github.com/GlitchyTurtle/avatar-addon
licence: GPL-3.0 · verdict: port (models, textures, particle specs, animations & ideas)
status: picked
created: 2026-12-05
tags: [inbox, picklist, avatar, fx, powers]
picked: 2026-12-05
---

# Avatar Addon (GlitchyTurtle) pick-list

GlitchyTurtle's **Avatar Addon** is **GPL-3.0** open source on GitHub (`GlitchyTurtle/avatar-addon`), so we can directly port its Bedrock geometry models (`dirt_block`, `dirt_block_small`, `tornado`, `spirit_player`), Bedrock casting animations (`air/earth/fire/water/tornado.json`, which our `KeyframeClip` already reads), particle specs/textures, and move designs into our 26.3 Fabric pack.

Tick every visual port, shrapnel reuse, and move/mechanic you want built, and use Notes to say which power or sorcery school should get it.

## Questions

### How should we use the Bedrock casting animations (`air/earth/fire/water.json`)? ^av-q-anims
**Andy's answer:** Port key casting poses for our elemental powers ^av-q-anims-port
The addon ships Bedrock player animation files for all four elements, and our client already has `KeyframeClip` to play Bedrock `.animation.json` clips on player models.
- (*) **Port key casting poses for our elemental powers** ^av-q-anims-port
  Adapt the best casting poses (wave sweep, spike stomp, flame arc, gust push) into Darktide, Cryo, Wind, Emberborn, and Sorcery moves where our procedural poses are stiff.
- ( ) **Keep our existing procedural poses, port models and particles only** ^av-q-anims-fxonly
  Only take the 3D models and particle effects; leave player body poses on our current system.

### Where should the Earth / Metal / Lava ideas go? ^av-q-earth
**Andy's answer:** Spread across Gravity, Stoneborn/Earthling heritage, and Sorcery ^av-q-earth-spread
We don't have a standalone Earthbending power in `Jaymo's Powers` yet — we have **Gravity** (block-tearing `BlockCluster`), **Earthling / Stoneborn** heritages, and **Kingdoms Sorcery**.
- (*) **Spread across Gravity, Stoneborn/Earthling heritage, and Sorcery** ^av-q-earth-spread
  Give Gravity the shrapnel/boulder throws and quake waves, Stoneborn/Earthling the seismic sense / pillars, and Sorcery the earth/magma spells.
- ( ) **Hold them for a dedicated Earth / Geo power later** ^av-q-earth-new
  Only port the shrapnel models now (for Darktide Water Needles, Cryo shards, etc.) and save the earth moves for a future power.

## Models and shrapnel reuse

- [x] **Earth shrapnel model (`dirt_block_small.geo.json`) for Darktide Water Needles** `S` ^av-shrapnel-needles
  Use the small tumbling chunk/shard geometry retextured in dark water & ink for Darktide's `X` Water Needles (volley and melee ring).
  For us: Port `dirt_block_small.geo.json` as a lightweight reusable shard renderer, tinted/textured per power.
  Notes:
- [x] **Reuse the shard/shrapnel model across other powers** `M` ^av-shrapnel-all
  Apply the same 3D shard geometry with per-element textures: ice shards for **Cryokinesis** (`CryoShards`), volcanic glass/cinder splinters for **Emberborn / Smoke**, gravel/stone shrapnel for **Gravity** (`BlockCluster` debris), and metal splinters for **Arsenal** / **Sorcery**.
  For us: One shared 3D shard entity/renderer in `MagicFx` with configurable texture/tint/spin so every elemental volley looks physical instead of flat particles.
  Notes: the crystal xeno should adapt the shard and ice abilities too, recolored in amethyst
- [x] **Large boulder/chunk model (`dirt_block.geo.json`) for Gravity & Earth spells** `S` ^av-model-boulder
  Heavier jagged rock chunk geometry for Gravity throws, stone spells, and boss/golem debris.
  For us: Optional visual upgrade for small `BlockCluster` throws and Sorcery earth projectiles.
  Notes:
- [x] **3D Tornado funnel model (`tornado.geo.json` + `tornado.json`)** `M` ^av-model-tornado
  Rotating layered 3D funnel mesh with dust swirl (`tornado_dust`, `air_tornado`).
  For us: Upgrade **Wind**'s Cyclone / tornado visuals and **Darktide**'s Maelstrom vortex swirl.
  Notes:
- [x] **Spirit Projection model (`spirit_player.geo.json`)** `S` ^av-model-spirit
  Glowing translucent spirit body for astral scouting or shade forms.
  For us: Optional visual for **Darktide** Night Shade / Mirror Shade, or **Wind**'s Spirit Projection if picked below.
  Notes: both, would this help mana spirits too? show me a preview

## Water and Ice effects & moves (Darktide, Cryo, Sorcery)

- [x] **Core Water FX suite (`tidal_wave`, `water_slice`, `water_wave_dynamic`, `water_splash`, `water_outburst`, `water_trail`, `water_dodge`)** `M` ^av-fx-water
  Port the addon's cohesive water particle look (curling waves, foam slices, splash bursts, loop trails, dodge mist) into `MagicFx`.
  For us: Shared across **Darktide** (Black Tide, Crescent, Surf, Geyser, Undertow, Waterskin stream) and **Kingdoms Water Sorcery**.
  Notes:
- [x] **Squid Ink & Life-Force Tie FX (`squid_ink`, `water_vanish`, `life_force_tie`)** `S` ^av-fx-ink
  Dark ink bursts, vanish puffs, and tether lines.
  For us: Use for **Darktide** Ink Marks, Undertow sink/surface, Shadow Harvest tether, and Strangling Lift.
  Notes:
- [x] **Ice FX & moves (`frost_breath`, `ice_spike`, `IceSpikeLine`, `IceBigSpike`, `IceThrow`)** `M` ^av-water-ice
  Sharp erupting ice spike lines, launching big ice spike, and thrown ice chunks with crisp frost breath particles.
  For us: Upgrade **Cryokinesis** (`CryoBreath`, `CryoShards`, `CryoRampart`, `CryoJavelin`) visuals and add an erupting spike-line option.
  Notes:
- [x] **Torrent (steerable water stream)** `M` ^av-water-torrent
  Steer a curving ribbon of water with your crosshair that draws from nearby water/waterskin and bursts on impact.
  For us: Great fit for **Water Sorcery** or a future **Darktide** fluid cast.
  Notes: water sorcery spectacle ability
- [x] **Healing Water (`water_healing`, `water_healing_area`, `FocusHeal`, `HealingCloud`)** `S` ^av-water-heal
  Glowing blue healing water wrap for single-target focus heal or area mist.
  For us: Fit into **Kingdoms Water Sorcery / Cleric** healing spells (or Tideborn heritage).
  Notes:
- [x] **Vine Grapple & Vine Hook (`plant_vine`, `plant_vines`, `VineGrapple`, `VineHook`)** `M` ^av-water-vines
  Lashing plant tendrils that pull you to a surface or yank a target in.
  For us: Fit into **Sylvan** heritage or **Nature Sorcery** (leaving Darktide focused on dark water/shadow).
  Notes: druid should get this too
- [x] **Full-Moon Bloodbending (`BloodBending`)** `M` ^av-water-blood
  Only under a full moon (High Tide peak): seize a living target in midair, puppet their movement, and slam them.
  For us: Natural tie-in with **Darktide**'s new moon-phase High Tide (or Dark Sorcery), upgrading/replacing Strangling Lift on full moons.
  Notes:

## Air effects & moves (Wind)

- [x] **Air FX suite (`air_blast`, `air_shockwave_dynamic`, `air_ring`, `air_rush`, `air_dodge`, `air_vanish`, `double_jump`)** `M` ^av-fx-air
  Clean wind rings, gust shockwaves, dodge trails, and double-jump puffs.
  For us: Upgrade **Wind** power's visual effects and **Kingdoms Air Sorcery**.
  Notes:
- [ ] **Air Scooter (`air_scooter`, `AirScooter`)** `M` ^av-air-scooter
  Ride a spinning ball of air over land and water at high speed, bouncing up slopes.
  For us: Mobility move or sprint-hold travel option for **Wind** (parallel to Darktide's Surf).
  Notes:
- [x] **Air Artillery & Wall Shot (`air_artillery`, `Artillery`, `WallShot`, `AirSniper`)** `S` ^av-air-sniper
  Long-range compressed air slugs and ricochet wall-shots.
  For us: Ranged polish for **Wind**'s offensive kit.
  Notes:
- [x] **Spirit Projection (`AirSpirit`)** `M` ^av-air-spirit
  Leave your body behind (vulnerable) and fly as a translucent spirit through walls to scout ahead.
  For us: High-mastery utility for **Wind** (or **Resonance** / **Spirit Sorcery**).
  Notes: should be unlocked for wind randomly once he masteres everything for 5 days. no warning
- [x] **Projectile Guidance (air-guided arrows)** `S` ^av-air-guidance
  Passive air stream that subtly curves your fired arrows/thrown weapons toward targets.
  For us: Passive perk for **Wind** users or **Archer / Air Sorcery**.
  Notes: all 3

## Fire and Lightning effects & moves (Emberborn, Smoke, Sorcery)

- [x] **Fire & Blue-Fire FX suite (`fire_wave`, `fire_wall`, `fire_disc`, `fire_spin`, `fire_breath`, `dragon`, `fire_blue_*`)** `M` ^av-fx-fire
  Sweeping fire arcs, spinning discs, walls, dragon spirals, and blue-flame variants for mastered/overheated casts.
  For us: Upgrade **Emberborn / Flame Avatar**, **Pyre (Xenoform)**, and **Fire Sorcery** (blue flame at high mastery or high Flourish).
  Notes: no blue flame
- [x] **Lightning FX & moves (`lightning`, `lightning_line`, `lightning_charge`, `LightningBurst`, `LightningSweep`, `Thunderclap`, `Electroshock`)** `M` ^av-fire-lightning
  Crisp jagged lightning arcs, sweeping shock beams, and close-range thunderclap burst.
  For us: Upgrade **Stormborn** heritage, **Darktide**'s passive trident lightning, and **Lightning Sorcery**.
  Notes:
- [x] **Combustion Beam (`combustion_blast`, `combustion_line`, `CombustionBeam`)** `M` ^av-fire-combustion
  Focused narrow line of superheated air that detonates in a delayed blast at impact.
  For us: High-tier move for **Emberborn / Flame Avatar** or **Fire Sorcery**.
  Notes:
- [x] **Fire Boosters / Fire Jump (`FireBoosters`, `FireJump`, `fire_sprint`)** `S` ^av-fire-mobility
  Jet-flame foot boosters for bursts of flight/gliding and explosive flame leaps.
  For us: Mobility upgrade for **Emberborn** (parallel to Wind flight and Darktide Surf).
  Notes: only accessible to flame avatars
- [x] **Dragon of the West (`dragonwest`, `DragonOfTheWest`)** `S` ^av-fire-dragon
  Wide roaring cone of flame breathed from the mouth with spiraling dragon trails.
  For us: Upgrade for **Flame Avatar** / **Emberborn** breath attack.
  Notes:

## Earth, Metal and Lava effects & moves (Gravity, Stoneborn, Sorcery)

- [x] **Earth & Magma FX suite (`spike`, `earth_shockwave_dynamic`, `earth_shield`, `earth_collect`, `earthquake`, `lava_blast`, `metal_blast`, `metal_line`)** `M` ^av-fx-earth
  Ground-crack rings, rising spikes, rock shields, lava splashes, and metallic cable lines.
  For us: Upgrade **Gravity** ground slams, **Stoneborn** moves, and **Earth/Lava Sorcery**.
  Notes:
- [x] **Shrapnel / Pebble Barrage (`ButterBarrage`)** `S` ^av-earth-barrage
  Rapid stream of `dirt_block_small` rock chunks torn from the ground and machine-gunned forward.
  For us: Great fit for **Gravity** or **Earth Sorcery**.
  Notes: both
- [x] **Earth Spike Line & Big Spike (`EarthSpikeLine`, `EarthBigSpike`)** `M` ^av-earth-spikes
  Line of jagged stone spikes erupting along your aim, or a single massive launch spike under a foe (or yourself).
  For us: Fit into **Gravity** or **Earth Sorcery**.
  Notes: both
- [x] **Seismic Sense (`SeismicSense`, `EarthSearch`)** `M` ^av-earth-seismic
  While standing on stone/earth (or sneaking), pulse out a ground wave that outlines nearby moving creatures or ores through walls.
  For us: Natural passive/active for **Stoneborn / Earthling** heritage or **Resonance**.
  Notes: stoneborn ability
- [x] **Metal Wire Hook (`MetalHook`, `metal_line`)** `M` ^av-earth-metalhook
  Shoot a taut metal cable to pull yourself to walls or yank armoured foes off balance.
  For us: Fit into **Arsenal** (grappling wire) or **Tinkerer / Metal Sorcery**.
  Notes: not arsenal
- [x] **Magma Surge (`MagmaSurge`, `lava_blast`)** `M` ^av-earth-magma
  Crack a glowing trench of molten rock forward that briefly scorches and slows anything crossing it.
  For us: Fit into **Emberborn** or **Earth/Fire Sorcery**.
  Notes:

## Utility and martial extras

- [x] **Returning Boomerang (`Boomerang`)** `S` ^av-util-boomerang
  Curving thrown boomerang that hits on the way out and returns to your hand.
  For us: Fun physical weapon for **Jaymo's Armory** (works great with the new Hold-Q throw / Thrower skill).
  Notes: use the balkon models
- [x] **Block / Parry Indicator FX (`block_indicator`, `bending_resistance`)** `S` ^av-util-blockfx
  Crisp geometric impact flash when blocking or parrying elemental hits.
  For us: Optional visual upgrade for our universal **Guard / Parry** sparks.
  Notes:
