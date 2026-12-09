# Avatar Addon (GlitchyTurtle) Credits

- **Source:** https://github.com/GlitchyTurtle/avatar-addon
- **CurseForge:** https://www.curseforge.com/minecraft-bedrock/addons/avatar-addon-vanilla-addon-1
- **Author:** GlitchyTurtle
- **Licence:** GNU General Public License v3.0 (GPL-3.0), full text in `LICENSE`.

## Ported Assets & Designs (avatar-addon-1)

- **3D Models & Textures:**
  - `dirt_block_small.geo.json` + `dirt_block_small.png` -> `MagicFx.SHARD` (`textures/fx/shard.png`), shared 3D tumbling shard renderer used by Darktide Water Needles, Cryo Shards, Emberborn/Smoke splinters, Gravity gravel, and Crystal Xeno (`Prism`) amethyst shards.
  - `dirt_block.geo.json` + `dirt_block.png` -> `MagicFx.BOULDER` (`textures/fx/boulder.png`), 3D tumbling boulder renderer used by Gravity and Kingdoms Earth Sorcery.
  - `tornado.geo.json` + `tornado.json` + `tornado.png` -> `MagicFx.TORNADO` (`textures/fx/tornado.png`), 5-tier rotating 3D tornado funnel mesh used by Wind Cyclone, Darktide Maelstrom, and Kingdoms Air Sorcery.
- **Bedrock Casting Animations:**
  - `air.json`, `earth.json`, `fire.json`, `water.json` -> `geckolib/animations/entity/avatar_*.animation.json`, read via `KeyframeClip` for elemental casting poses.
- **FX & Move Designs:**
  - Water & Ink FX suite (`tidal_wave`, `water_slice`, `water_wave_dynamic`, `water_splash`, `water_outburst`, `water_trail`, `water_dodge`, `squid_ink`, `water_vanish`, `life_force_tie`) adapted into `WaterInkFx` / `MagicFx`.
  - Ice FX & moves (`frost_breath`, `ice_spike`, `IceSpikeLine`, `IceBigSpike`, `IceThrow`) adapted for Cryokinesis and amethyst Crystal Xeno (`Prism`).
  - Water Sorcery `Torrent`, `FocusHeal`, and `HealingCloud` adapted for Kingdoms `WaterArts`.
  - Full-moon `BloodBending` adapted for Darktide's Strangling Lift during full moon nights.

## Ported Designs (avatar-addon-2c, Earth, Metal, vines and extras)

- Earth FX (`spike`, `earth_shockwave_dynamic`, `earth_shield`, `earth_collect`, `earthquake`, `metal_blast`, `metal_line`) -> `EarthFx` (Gravity's shockwave, comet ram, earthboard and the new orders; Stoneborn Shield Wall).
- `ButterBarrage`, `EarthSpikeLine`, `EarthBigSpike` -> Gravity's rock-wheel orders (`GravityEarthOrders`) and Kingdoms Earth Sorcery (`EarthAvatarArts`).
- `MetalHook` -> Gravity's scrap cable and the Tinkerer's wrist cable (`WristCable`).
- `VineGrapple`, `VineHook` -> Kingdoms `VineArts` (Druid Greenwarden, Sylvan, Wild Sorcery).
- `SeismicSense`, `EarthSearch` -> Kingdoms `StoneSense` (Stoneborn).
- `block_indicator` -> `BlockFlash` (guards and parries against power and spell hits).
- The returning boomerang idea -> a polish of Balkon's WeaponMod boomerang (`WeaponModBoomerangMixin`); the Addon's own Boomerang (a spell reflect) is not ported.
