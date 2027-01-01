---
status: in-review
branch: codex/tide-weapons
mods: Powers, Kingdoms
started: 2027-01-01
owns:
  - tools/gen_tide_blade.py
  - Contact.java
  - BladeBind.java
  - ContactClient.java
  - MagicFx.java
  - MagicFxClient.java
  - DarktideGuard.java
  - tide_blade assets
  - whaling_harpoon assets
---
# Darktide's water katana and the whaler's harpoon

## What changed

The Blade of Dark Water (`jaymospowers:tide_blade`) has a curved ink-blue blade, a pale moving edge, a brass-rimmed oval guard and a diamond-bound grip. Four bands of water flow along the blade over 16 frames. The grip stays still. The measured reach stays at 0.82 blocks.

Hits, wall strikes, blade clashes, binds and guard deflections spray dark droplets with blue highlights. They fall under gravity and share the combat particle limit of 48 per second per viewer, or 12 in low-end mode. Ordinary metal weapons still spark.

The Kingdoms whaler's harpoon (`jaymoskingdoms:harpoon`) has a slim ash shaft, red binding, a white knot and two swept barbs. It sits at a 32-degree angle in third person and measures about 1.8 blocks from butt to point. All carriers use it. The Storm Harpoon, Powers Armory harpoon and thrown whaling projectile keep their existing models.

## Play checks

- Draw the water blade with X and empty hands. Watch the current wrap around and check the pale edge at night.
- Strike a wall, cross blades, parry an arrow and hit armour. Compare with an ordinary sword and repeat on Low.
- Check the harpoon in the drowned crew shot, in each hand and through a throw.

## Done

Local commit `04008a565c` on `codex/tide-weapons`. The code is local, with no PR or deployment. Change notes are in `changes/powers/tide-weapons.md` and `changes/kingdoms/tide-weapons.md`.

Both Gradle builds passed. Verified the models, particle assets and animation metadata in the jars. Six offline views per weapon showed no detached parts. The katana silhouette stayed unchanged through the texture pass. All 16 frames, the wraparound and both hands' grip transforms passed. Offline views approximate lighting and sample face colours. In-game motion, splashes, shaders and performance remain untested.
