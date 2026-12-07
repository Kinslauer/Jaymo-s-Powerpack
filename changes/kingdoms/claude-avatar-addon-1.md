# Avatar Addon 1: Water Sorcery Torrent, Healing Water, and 3D Sorcery FX

Ported Water Sorcery moves and 3D elemental FX hooks from GlitchyTurtle's Avatar Addon (GPL-3.0):

- **Water Torrent (`water_torrent`):** Added a high-tier Water Sorcery spectacle ability (`ElementArts`, `WaterArts`) that lets the caster steer a curving ribbon of water with their crosshair, gains bonus strength when wet, and crashes in a wave burst on impact or release.
- **Healing Water (`focus_heal`, `healing_cloud`):** Added single-target Focus Heal (cleanses, heals, and grants brief Regeneration in a glowing aqua wrap) and area Healing Cloud (held luminous water mist that continuously heals and cleanses nearby allies while soaking foes), also open to Clerics and Druids.
- **3D Sorcery FX (`Fx`, `EarthArts`, `AirArts`):** Exposed `Fx.shard`, `Fx.shardBurst`, `Fx.boulder`, and `Fx.tornado` through `MagicFx` reflection (with vanilla particle fallbacks when Powers is absent), wiring 3D boulders/shards into Earth `Impale` and the 3D rotating tornado funnel into Air `Cyclone`.
- Added scroll items, models, distinct textures, and `lang/parts/avatar_water_arts.json`.

Not tested in-game (built and verified via Gradle and `tools/pr_checks.py`).
