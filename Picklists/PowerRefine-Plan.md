---
type: plan
status: built
created: 2026-12-05
tags: [plan, darktide, arsenal, avatar, powers]
---

# Power Refinement Plan (Darktide, Arsenal & Avatar Addon)

Covers three completed pick-lists from 2026-12-05:
- `Picklists/Darktide-rework pick-list.md` (43/47 ticked, 3 questions answered)
- `Picklists/Arsenal-rework pick-list.md` (31/31 ticked, 3 questions answered)
- `Picklists/Avatar-addon pick-list.md` (29/30 ticked, 2 questions answered)

## Source and licence
- **Darktide & Arsenal:** own code in `Jaymo's Powers` (`src/main/java/com/jaymospowers/power/darktide/`, `.../arsenal/`, `src/client/...`) and `Jaymo's Kingdoms` (`kingdoms/src/client/java/com/jaymoskingdoms/client/hair/IhgHair.java`).
- **Avatar Addon (GlitchyTurtle):** `https://github.com/GlitchyTurtle/avatar-addon` (`https://www.curseforge.com/minecraft-bedrock/addons/avatar-addon-vanilla-addon-1`), **GPL-3.0** — models (`dirt_block.geo.json`, `dirt_block_small.geo.json`, `tornado.geo.json`), Bedrock animations (`air/earth/fire/water/tornado.json` via `KeyframeClip`), particle specs/textures, and move designs may be ported with credit (`licenses/avatar-addon/`).
- **`spirit_player.geo.json` note:** Keep existing articulated `SpiritFigure` + `SpiritArms` for Mana Spirits; render the player's own articulated model with a translucent glow pass for Wind Spirit Projection and Darktide Shade rather than the single-bone static Steve statue.

## Rules every patch keeps
- Build with `./gradlew build` (and Kingdoms/Kitchen if touched) before opening a PR; no version numbers in code comments.
- Check `.claude/rules/*.md` for any touched paths.
- Keep `AGENTS.md` check-don't-assume rules: no invented classes/methods, verify every row against the ask.

---

## Track 1: Darktide Rework (4 patches)

### `darktide-rework-1`: Clip Fixes & First-Person Feel
Rows: `dt-fix-hair`, `dt-fix-sword`, `ar-no-holster`
- **`IhgHair.java`:** Skip drawing Immersive Hair Growth 3D hair when rendering the local player's own first-person camera body (`FirstPersonCompat.isCameraBody` / camera entity in first person outside preview screens) so hair never clips into FOV.
- **First-person sword & vanilla spear swings:** Fix `tide_blade.json` display transforms (proper katana grip instead of plain `minecraft:item/handheld`), align first-person swings for katana / `tide_blade` and vanilla spears with Combo Clash & First-person Model, and prevent `DarktidePose` from fighting normal attack swings.
- **No holstered conjured weapons:** Filter `Summoned.is(stack)` (both Darktide and Arsenal) out of `BodyWeapons` / hip-belt holstering so conjured weapons never show holstered; when stashed, they are pulled fresh when ready.

### `darktide-rework-2`: Tab Toolbelt Wheel (Darktide Forms & Arsenal Stances)
Rows: `dt-fix-arms-wheel`, `dt-add-dagger-item`, `dt-add-hud-clean`, `ar-wheel-stances` (Questions: `dt-q-arms = dt-q-wheel`)
- **Darktide conjured weapon & Tab wheel:** Unify `Tap X` (`DarktideBlade`) and `Sneak + C` (`DarktideTide.cycleArms`, removed). Spawn the conjured weapon once, then swap forms on the **Tab toolbelt wheel** (Katana, Twin Daggers, Tide Fists, Dismiss; Tab tap quick-swaps mid-combo keeping `SwapString`). Use WeaponMod models with the tide recolor (and dedicated conjured items recognized by `DarktideWeapons`), each using its respective stance. After Maelstrom ultimate, grant the conjured Trident (vanishes on dismiss, idle, or scroll).
- **Arsenal 4 stances on Tab wheel:** Extend `Toolbelt` / `ToolbeltScreen` to swap Arsenal's four stances: **up = Footwork, down = Guard, left = Far, right = Close**. One tap enters a stance with portal/void/tide aura; the stance pose plays until cancelled by an action or finished.
- **HUD & H menu:** Show active Darktide weapon form on `DarktideHud` and update `KeyGuide` (H menu) for both Darktide and Arsenal.

### `darktide-rework-3`: Darktide Control Remap & Combat Polish
Rows: `dt-fix-sprint-misfire`, `dt-guard`, `dt-r-strike`, `dt-r-pounce`, `dt-g-crescent`, `dt-g-inkcross`, `dt-g-barrage`, `dt-v-undertow`, `dt-b-blacktide`, `dt-b-riptide`, `dt-x-gedan`, `dt-sneak-x-needles`, `dt-marks`, `dt-dodges`, `dt-cripple`, `dt-z-veil` (removed), `dt-necro-*`, `dt-sprint-*`, `dt-sneak-*`
- **Remove Sprint + R/G/V/B hijack** from `DarktidePower.onKey`.
- **Strong attacks:** Dark Strike (Katana), Pounce (Knives), Water Beam (Fists).
- **Main keys:** `R` Undertow · `G` Crescent (directional blockable) / Ink Cross / Fang Barrage · `V` Black Tide · `B` Gedan: Stillwater (Katana) / Riptide Dash (Knives) · `X` Water Needles (no sneak).
- **Guard combos (`F`):** `F + LMB` detonates Ink Marks; `F + RMB` stays kick.
- **Movement & Shadow/Water:** `Sprint + Hold Space` = Surf · `Shift + R/V/B` = Geyser / Strangling Lift / Devouring Pit · `Z` tap = Shadow Orders & Guard Bond, `Z` hold = Harvest, `Sneak + Z` = Soul Menu.
- **Cuts & Passives:** Remove Veil (Darktide nameplate hidden passively), remove Whirlpool and Water Dome; make Shoal, drowned ally, and trident lightning passive; move Trident Jab to the 4th hit of the trident combo. Keep Crippling on a clean bind, bonus dodge feathers/evasion, and all Necromancy army extras.

### `darktide-rework-4`: Darktide Progression, Moon Tides, Shade Rebirth & Polish
Rows: `dt-flow-tide`, `dt-dark-wet-passive`, `dt-drowned-dark`, `dt-shade`, `dt-c-drown`, `dt-c-maelstrom`, `dt-mirror`, `dt-edge`, `dt-vessels`
- **No ascension / no cure:** Remove Darktide ascension and Conduit cure; Darktide awakens from negative alignment only.
- **Moon-phase Tides:** Rename Ebb/High/Spring to **Low Tide / High Tide** driven realistically by Minecraft moon phases instead of arbitrary Flow-threshold announcements.
- **Trident scaling & Flourish gates:** Trident starts at default damage, scales 5× with Mastery, and keeps all enchants; Drown gated at `70%` Flourish; Maelstrom locked until `>90%` Flourish.
- **Night Shade Rebirth:** 10s sunlight grace with extreme blinding washout POV (reaching shade or water saves you); become tangible again by absorbing all held souls (minimum 3; if more than 3, absorbs all).
- **Mirror Shade & Bauble Waterskins:** Mirror Shade mimics taunts and emotes; Kitchen waterskins can be worn as baubles with visible water streaming from them when fueling Darktide water moves.

---

## Track 2: Arsenal Rework (2 patches)

### `arsenal-rework-1`: Arsenal Stance-Driven Controls & Combat Polish
Rows: `ar-ult-flourish`, `ar-fix-sprint`, `ar-r-reach`, `ar-r-anywhere`, `ar-r-pin`, `ar-g-return`, `ar-v-barrage`, `ar-b-chains`, `ar-x-cannons`, `ar-jump-ride`, `ar-c-hundred`, `ar-c-seal`, `ar-stance-*`, `ar-axe-throw`, `ar-wing`, `ar-wing-orders`, `ar-void-*`, `ar-relics`, `ar-special-pulls`
- **Ultimates Flourish gate:** Lock `Hundred Blades` and `Rift Seal` until `>90%` Flourish.
- **Rummage:** Make rummaging sticks and rocks craftable.
- **Rift Chains (`B`):** Hold generates chains; tap pulls bound target to you, or pulls you to a targeted location.
- **Far Stance Attendant Blades:** Access `ArsenalWing` only in Far stance via `Shift + F` tap; orders / Closing Ring on a single `F` tap (remove manual flying).
- **Void Arsenal:** Move Void Blinks (`Blink`, `Blink Strike`, `Vanish`, `Sky Drop`, `Flicker`) into **Footwork stance** on default keys instead of Sprint; trigger **Endless Fall** on `Tap V` when aimed at an enemy.

### `arsenal-rework-2`: Arsenal `]` Powers Tab & Travel Wheel
Rows: `ar-z-pocket`, `ar-places`, `ar-sprint-g-surface` (Question: `ar-q-travel = ar-q-zwheel`)
- Add a **Powers tab** to the `]` wheel (`ActionWheelScreen`) containing the Standing Portals / Places menu and Surface so travel/portal menus are completely off combat keys (`Sneak + R` stays Pin Weapon, `Sneak + G` freed, `Sprint + G` removed).
- Keep `Tap Z` = Pocket Dimension (with Emberborn Nether flip) and `Hold Z` = Travel wheel (Pocket, Places, Surface).

---

## Track 3: Avatar Addon GPL-3.0 Port (2 patches)

### `avatar-addon-1`: Shared 3D Models, Casting Animations, Water/Ink/Ice FX & Water Sorcery
Rows: `av-shrapnel-needles`, `av-shrapnel-all`, `av-model-boulder`, `av-model-tornado`, `av-model-spirit`, `av-fx-water`, `av-fx-ink`, `av-water-ice`, `av-water-torrent`, `av-water-heal`, `av-water-blood` (Question: `av-q-anims = av-q-anims-port`)
- Add `licenses/avatar-addon/` (GPL-3.0 credit for GlitchyTurtle).
- Port `dirt_block_small.geo.json` (shared 3D shard renderer: Darktide Water Needles, Cryo shards, Emberborn/Smoke splinters, Gravity gravel, Crystal Xeno amethyst shards + ice abilities), `dirt_block.geo.json` (boulders), `tornado.geo.json` + `tornado.json` (Wind Cyclone / Maelstrom swirl), and key Bedrock casting poses via `KeyframeClip`.
- Port Water & Ink FX suite for Darktide and Kingdoms Water Sorcery, plus Ice FX/moves (`IceSpikeLine`, `IceBigSpike`, `IceThrow` for Cryo + amethyst Crystal Xeno), Water Sorcery **Torrent** (spectacle) & **Healing Water**, and Darktide full-moon **Bloodbending**.

### `avatar-addon-2`: Air, Fire/Lightning, Earth/Magma & Utility Moves
Rows: `av-fx-air`, `av-air-sniper`, `av-air-spirit`, `av-air-guidance`, `av-fx-fire` (no blue flame), `av-fire-lightning`, `av-fire-combustion`, `av-fire-mobility`, `av-fire-dragon`, `av-fx-earth`, `av-earth-barrage`, `av-earth-spikes`, `av-earth-seismic`, `av-earth-metalhook`, `av-earth-magma`, `av-water-vines`, `av-util-boomerang`, `av-util-blockfx` (Question: `av-q-earth = av-q-earth-spread`)
- **Air (Wind):** Air FX suite, Air Artillery & Wall Shot, **Projectile Guidance** (Wind, Archer, Air Sorcery), and **Spirit Projection** (unlocked randomly for Wind after mastering everything for 5 days, no warning; uses articulated player model with translucent aura).
- **Fire & Lightning:** Fire FX suite (**no blue flame**), Lightning FX & moves (Stormborn, Darktide trident lightning, Lightning Sorcery), Combustion Beam, Dragon of the West, and **Fire Boosters / Fire Jump** (Flame Avatars only).
- **Earth, Metal, Vines & Utility:** Earth/Magma FX suite, Pebble Barrage & Earth Spikes (both Gravity & Earth Sorcery), **Seismic Sense** (Stoneborn ability), **Metal Wire Hook** (Tinkerer / Metal Sorcery — **not Arsenal**), Magma Surge, **Vine Grapple & Vine Hook** (Sylvan, Nature Sorcery, and **Druid**), **Returning Boomerang** (using Balkon models), and Block/Parry Indicator FX.

## 2026-12-09 update
Fully built and merged: Darktide 1-4, Arsenal 1-2, Avatar 1, Avatar 2a/2b/2c (#2974, #2976, #2981).
