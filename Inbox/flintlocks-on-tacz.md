---
status: open
for: any
from: Claude (Andy's flintlocks-on-TaCZ ask, 2026-12-06)
asked: 2026-12-06
claimed_by: 
pr:
suggested_owns:
  - src/main/java/com/jaymospowers/armory/TaczGuns.java
  - src/main/java/com/jaymospowers/armory/OldGuns.java
  - src/main/java/com/jaymospowers/armory/GunBlast.java
  - a new gunpack under src/main/resources/assets/jaymospowers/custom/ and its generator tools/gen_tacz_flintlocks.py
  - art/guns/*.bbmodel (new TaCZ versions)
---

# Flintlocks on TaCZ: new models for every old-world firearm

**Andy's ask (2026-12-06):** "i want to add a new flintlock blunderbuss and musket model if possible using tacz framework, then extending that to all our old world firearms." Guide to build to: https://tacwiki.mcma.club/model_guide/ (and the gun pack pages, https://tacwiki.mcma.club/gunpack/; source https://github.com/MCModderAnchor/tacwiki).
**Pick-list:** `Picklists/Flintlocks on TaCZ pick-list.md`, page https://claude.ai/artifact/3HeLQCMamFPyjwDTZq9hee (db `picks/andy`).

**History, read first:** we did this once. 2026-10-14 the flintlocks became TaCZ guns (PR #158, our own models, `jaymos_flintlocks` gunpack from `tools/gen_tacz_guns.py`); 2026-10-22 commit 9cfb094a72 "Take out the TaCZ flintlocks" removed them because Andy didn't like them. `git show 9cfb094a72` and the files it deleted are the starting point (gunpack registration via TaCZ `ResourceManager.registerExportResource`, the cleanup of the exported copy in `.minecraft/tacz` on launch: undo that).

**Why Andy didn't like them (his note, keep every word):** "there wasnt any hammer falling, spark or reload animation, and the weapons were held incorrectly in hand". So this time, for every gun:
- the **hammer (cock) falls** on firing, the **flint sparks** in the pan, then the powder flashes (a separate bone for the cock, frizzen and pan; TaCZ animation per shot);
- a **full reload animation** (half-cock, prime the pan, close the frizzen, powder and ball down the muzzle, the ramrod, full cock), sound-timed;
- **held correctly**: TaCZ positioning groups `iron_view`, `idle_view`, `ground`, `thirdperson_hand`, `fixed`, and the hand groups `lefthand_pos` / `righthand_pos` (gunpack/gun_positioning and gunpack/hand_pos pages), checked in first and third person. Long guns at the shoulder, pistols one-handed.
- Before calling a gun done, render it in its idle, aim, fire and reload poses (Blockbench or Blender, `C:\ArtCraft`) and put the renders on a page for Andy.

**Andy's picks:**
- Who uses them: **everyone, players and NPCs** (musketeers `Muskets`, pirates `Pirates`, caravan guards `Musketoon`, early gunners `EarlyGuns`, the Void Armory `ArsenalFlintlock`). (default kept)
- WeaponMod's guns: **replaced**, hidden and swapped for the TaCZ ones (existing items in worlds should turn into the new ones).
- TaCZ Overhaul's handling: **applies later, once ported** (that port waits on M1k3hh's written permission; the Overhaul jar is code only, no gun models: `C:\Users\toopo\OneDrive\Desktop\Reference Mods\TaCZ_Overhaul_2.1.jar`, ARR). Build the flintlocks first. (default kept)
- Guns, in this order, all ticked: **musket, blunderbuss** (first patch), then flintlock pistol (incl. one in each hand, `DualFlintlocks`/`FlintlockDraw`), musket with bayonet, musketoon (fires cannonballs), handgonne, arquebus, the Void Armory's flintlocks.

**Rules:**
- Models ours, built to the guide: 48 grid = 1 metre, symmetric about the Z-Y plane, barrel facing north, sizes in 0.125 steps, per-face textures, gunmetal low saturation blue-grey, no pure black or white, small inflate against z-fighting, Bedrock export. Our existing GeckoLib models in `art/guns/` (CREDITS.md, LICENSE.txt) can be the starting shape.
- TaCZ default pack art is CC BY-NC-ND: don't copy or change it. TaCZ stays hidden from JEI and creative (Decision 2026-11-18): our flintlocks must show as our items, not TaCZ's.
- Keep what the old guns do today: `GunBlast` (fire, smoke), `OldGuns` loading rules, dual flintlocks, Arsenal air guns, the musketoon's cannonballs, handgonne/arquebus `GunBall`.
- Split it: patch 1 musket + blunderbuss (framework, gunpack, generator, both models, NPC swap for musketeers); later patches one or two guns each. Each its own PR, CI green, never merged by the agent.

## Notes
- 2026-12-06 15:33 flintlocks-on-tacz-1's claim had no sign of work for 30 min: handed back as open.
- 2026-12-06 19:58 Patch 1 (gunpack framework, musket and blunderbuss) opened as PR #2865 (in-review).
- 2026-12-09 12:36 2026-12-09 12:36 Patch 3 (musket with bayonet + musketoon) claimed; 10 questions on https://claude.ai/artifact/WoQKcyWQ9KAfbKvZueKD5x (db picks/andy), build after Andy saves.
- 2026-12-09 08:17 claude-cloud-power-parity-thread's claim had no sign of work for 30 min: handed back as open.
