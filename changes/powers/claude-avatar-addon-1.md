# Avatar Addon 1: Shared 3D shrapnel, boulder and tornado models, casting poses, Water/Ink/Ice FX and full-moon Bloodbending

Ported GPL-3.0 assets and move designs from GlitchyTurtle's Avatar Addon (`licenses/avatar-addon/`):

- **Shared 3D model shapes (`MagicFx` / `MagicFxClient`):** Added `SHARD` (`dirt_block_small.geo.json`), `BOULDER` (`dirt_block.geo.json`), and `TORNADO` (`tornado.geo.json` + `tornado.json` 5-tier rotating funnel) with neutral normalized textures tinted per element. Wired 3D shards into Darktide `X` Water Needles (ring and volley), Cryokinesis `CryoShards`, Emberborn `EmberFireball`, Smoke `SmokeBomb`, Gravity `GravityRocks`, and Crystal Xeno `Prism` (amethyst); wired 3D boulders into Gravity rock throws and Cryo/Prism throws; wired the 3D tornado funnel into `WindCycloneFunnel` and `DarktideMaelstrom`.
- **Bedrock casting animations (`AvatarCastingPoses`):** Ported `air`, `earth`, `fire`, and `water` Bedrock animation clips via `KeyframeClip` and blended them into `DarktidePose`, `CryoPose`, `WindMovePose`, and `SmokeMovePose`.
- **Water & Ink FX suite (`WaterInkFx`):** Added typed Water, Ink, and Ice FX compositions (`tidalWave`, `waterSlice`, `waterSplash`, `waterOutburst`, `waterTrail`, `waterDodge`, `squidInk`, `waterVanish`, `lifeForceTie`, `frostBreath`, `iceSpikeBurst`) wired into Darktide looks and Strangling Lift.
- **Ice FX & moves (`CryoSpikes`):** Added Ice Spike Line, Big Spike, and Ice Throw for Cryokinesis (`Sprint + B` and `Sprint + G`) and recolored in amethyst for Crystal Xeno `Prism` (`Sneak + B` and `Sneak + R`).
- **Darktide full-moon Bloodbending (`DarktideFlow`, `DarktidePit`):** Under a full moon (`DarktideFlow.fullMoon`), Strangling Lift (`Shift + V`) escalates into Bloodbending, seizing up to 3 foes in midair, puppeting them along the caster's crosshair with crimson `lifeForceTie` tethers, and slamming them on expiry or re-press.
- **Spirit / Shade translucent articulated model (`SpiritPlayerPass`):** Renders the player's own articulated model with a translucent spectral aura pass for Darktide Night Shade and Mirror Shade (`DarktideMirrorClient`), while keeping `SpiritFigure` and `SpiritArms` untouched for Mana Spirits.

Not tested in-game (built and verified via Gradle and `tools/pr_checks.py`).
