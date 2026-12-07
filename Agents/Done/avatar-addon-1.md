---
status: done
task: avatar-addon-1
branch: claude/avatar-addon-1-port
with: 
pr: 2870
mods: Powers, Kingdoms
versions: 
started: 2026-12-06
owns:
  - src/main/resources/licenses/avatar-addon/**
  - src/main/resources/assets/jaymospowers/textures/fx/shard.png
  - src/main/resources/assets/jaymospowers/textures/fx/boulder.png
  - src/main/resources/assets/jaymospowers/textures/fx/tornado.png
  - src/main/resources/assets/jaymospowers/geckolib/animations/entity/avatar_*.animation.json
  - src/main/java/com/jaymospowers/core/fx/MagicFx.java
  - src/main/java/com/jaymospowers/core/fx/WaterInkFx.java
  - src/client/java/com/jaymospowers/client/fx/MagicFxClient.java
  - src/client/java/com/jaymospowers/client/fx/AvatarCastingPoses.java
  - src/client/java/com/jaymospowers/client/fx/SpiritPlayerPass.java
  - src/client/java/com/jaymospowers/client/power/darktide/DarktideMirrorClient.java
  - src/client/java/com/jaymospowers/client/power/darktide/DarktidePose.java
  - src/client/java/com/jaymospowers/client/power/cryo/CryoPose.java
  - src/client/java/com/jaymospowers/client/power/wind/WindCycloneFunnel.java
  - src/client/java/com/jaymospowers/client/power/wind/WindMovePose.java
  - src/client/java/com/jaymospowers/client/power/smoke/SmokeMovePose.java
  - src/main/java/com/jaymospowers/power/darktide/DarktideNeedles.java
  - src/main/java/com/jaymospowers/power/darktide/DarktideLooks.java
  - src/main/java/com/jaymospowers/power/darktide/DarktideMaelstrom.java
  - src/main/java/com/jaymospowers/power/darktide/DarktideFlow.java
  - src/main/java/com/jaymospowers/power/darktide/DarktidePit.java
  - src/main/java/com/jaymospowers/power/darktide/DarktideMoves.java
  - src/main/java/com/jaymospowers/power/darktide/DarktideMarks.java
  - src/main/java/com/jaymospowers/power/darktide/DarktideDodges.java
  - src/main/java/com/jaymospowers/power/darktide/DarktideSouls.java
  - src/main/java/com/jaymospowers/power/cryo/CryoPower.java
  - src/main/java/com/jaymospowers/power/cryo/CryoShards.java
  - src/main/java/com/jaymospowers/power/cryo/CryoSpikes.java
  - src/main/java/com/jaymospowers/power/cryo/CryoBreath.java
  - src/main/java/com/jaymospowers/power/cryo/CryoRampart.java
  - src/main/java/com/jaymospowers/power/cryo/CryoJavelin.java
  - src/main/java/com/jaymospowers/power/xenoform/forms/Prism.java
  - src/main/java/com/jaymospowers/power/gravity/GravityRocks.java
  - src/main/java/com/jaymospowers/power/ember/EmberFireball.java
  - src/main/java/com/jaymospowers/power/smoke/SmokeBomb.java
  - src/main/resources/assets/jaymospowers/lang/parts/darktide.json
  - src/main/resources/assets/jaymospowers/lang/parts/cryo.json
  - kingdoms/src/main/java/com/jaymoskingdoms/Fx.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ElementArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/WaterArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/EarthArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/AirArts.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/avatar_water_arts.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/items/scroll_of_water_torrent.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/items/scroll_of_focus_heal.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/items/scroll_of_healing_cloud.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/models/item/scroll_of_water_torrent.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/models/item/scroll_of_focus_heal.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/models/item/scroll_of_healing_cloud.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/item/scroll_of_water_torrent.png
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/item/scroll_of_focus_heal.png
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/item/scroll_of_healing_cloud.png
  - changes/powers/claude-avatar-addon-1.md
  - changes/kingdoms/claude-avatar-addon-1.md
---
# Avatar Addon 1: Shared 3D shrapnel/boulder/tornado models, casting poses & Water/Ink/Ice FX

**Task:** Implement `avatar-addon-1` from GlitchyTurtle's GPL-3.0 Avatar Addon: shared 3D shard/boulder/tornado renderers in `MagicFx`, ported Bedrock casting animations via `KeyframeClip`, Water & Ink FX suite, Ice FX/moves for Cryo + amethyst Crystal Xeno (`Prism`), Kingdoms Water Sorcery Torrent (spectacle) & Healing Water, Darktide full-moon Bloodbending, and translucent articulated player model pass for Spirit Projection / Shade.

## Plan
- Add `licenses/avatar-addon/` GPL-3.0 licence and credits.
- Add `SHARD`, `BOULDER`, and `TORNADO` 3D model shapes to `MagicFx` / `MagicFxClient` and Kingdoms `Fx`.
- Port Bedrock casting animations (`air`, `earth`, `fire`, `water`) via `KeyframeClip` and wire into Darktide, Cryo, Wind, Smoke poses.
- Wire 3D shards/boulders/tornado into Darktide Needles/Maelstrom, Cryo Shards/Spikes, Emberborn/Smoke splinters, Gravity rocks, Wind Cyclone, and Crystal Xeno (`Prism`).
- Add `WaterInkFx` suite, Cryo + amethyst `Prism` Ice Spike Line / Big Spike / Ice Throw, Darktide full-moon Bloodbending, and `SpiritPlayerPass`.
- Add Kingdoms Water Sorcery Torrent (spectacle), Focus Heal, and Healing Cloud with scrolls and lang.

## Notes
- Keeping `SpiritFigure` + `SpiritArms` untouched for Mana Spirits.
- Branch `claude/avatar-addon-1` was held by an older stalled worktree, so work is on `claude/avatar-addon-1-port` from fresh `origin/master`.

## Done
- Opened PR #2870 (`https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2870`).
- Players get shared 3D shard/boulder/tornado renderers across Darktide, Cryo, Emberborn, Smoke, Gravity, Wind, Crystal Xeno (`Prism`), and Kingdoms Sorcery; ported Bedrock casting clips via `KeyframeClip`; Water & Ink FX suite; Cryo & amethyst `Prism` Ice Spike Line / Big Spike / Ice Throw; Darktide full-moon Bloodbending; Kingdoms Water Torrent (spectacle), Focus Heal, and Healing Cloud; and translucent articulated player model pass for Night Shade / Mirror Shade (Mana Spirits keep `SpiritFigure` + `SpiritArms`).
- Built both Powers and Kingdoms (`BUILD SUCCESSFUL`) and passed `python tools/pr_checks.py`. Not tested in-game.
- 2026-12-06 20:44 PR #2870 is merged into master; moved to Agents/Done.
