---
type: picklist
source: Darktide gameplay audit and clip review (Clip 2026-12-04 23-33-03.mp4)
url:
licence: own code · verdict: rework
status: picked
created: 2026-12-05
tags: [inbox, picklist, darktide, combat]
picked: 2026-12-05
---

# Darktide rework pick-list

Everything Darktide can currently do, plus the bugs seen in the clip and suggested fixes/additions. Right now Darktide has four overlapping sub-kits stacked onto the same keys (blade parry-fighter, shadow necromancer, sea-bender `Sneak + R/G/V/B`, and Awakening `Sprint + R/G/V/B` moves), two separate weapon-conjure systems (`Tap X` only spawns a katana that cannot split; `Sneak + C` Tide Arms only splits real Balkon blades once Ascended), and two visible client bugs in the clip (3D Immersive Hair Growth hair clipping into first-person FOV, and the sword model/swing misaligning in first person).

**How to use this list:** Tick everything you want to **fix, add, or keep**. Leave unticked anything you want **removed**, and use the Notes box on any row to say how you want it changed or rebound.

## Questions

### How should conjured weapons and form-swapping work? ^dt-q-arms
**Andy's answer:** Spawn once, then swap forms on the Tab toolbelt wheel ^dt-q-wheel (note: extend this to arsenal's stances, one tap to enter a stance with portal/void/tide aura the stance ends when you move or swap to a stance, then playing that stance's pose until you cancel the animation with an action or let it play. , then the wheel swaps to the four stances up footwork down guard left far right close.)
Right now `Tap X` summons `tide_blade` (katana only, cannot split), while `Sneak + C` (`Tide Arms`) only works once Ascended with a real Balkon blade and actually deletes `tide_blade`.
- (*) **Spawn once, then swap forms on the Tab toolbelt wheel** ^dt-q-wheel
  Tap X (or pick on the wheel) to conjure your Tide Weapon. While it's out, holding Tab shows form slices (Katana, Twin Daggers, Tide Fists, Dismiss) and tapping Tab quick-swaps between your last two forms. Works from the start without needing a real Balkon blade, and removes `Sneak + C`.
- ( ) **Keep Tap X + Sneak + C, just allow Tide Blade to split too** ^dt-q-split-only
  Keep `Sneak + C` as the weapon-cycle key and let `tide_blade` split into conjured daggers and fists.
- ( ) **Put weapon forms on their own wheel (e.g. hold X or ] wheel)** ^dt-q-xwheel
  Keep Tab strictly for physical toolbelt items and put Darktide's weapon forms on a separate radial wheel.

### How should Darktide's overall kit be focused? ^dt-q-identity
**Andy's answer:** Keep all pillars, just reorganize keys and fix combat feel ^dt-q-all
Darktide currently mixes blade combat, necromancy/shadow army, sea-bending (`Sneak + R/G/V/B`), and shadow-control (`Sprint + R/G/V/B`), which causes key conflicts and bloat.
- (*) **Trim overlapping extras, keep core Blade + Shadow + Water identity** ^dt-q-trim
  Keep the blade/dagger parry-fighter, Flow/Tide, core moves, and only the Shadow/Water extras you tick below; cut redundant sea-bender / sprint-modifier sprawl.
- ( ) **Keep all pillars, just reorganize keys and fix combat feel** ^dt-q-all
  Keep everything you tick, mainly fixing key misfires, weapon forms, and animations.
- ( ) **Split Necromancy or Sea-bending out into another power later** ^dt-q-split-power
  Strip Darktide down to a clean dark-water blade/shadow fighter and move the army or sea-bender kit elsewhere later.

### What should happen to the Sprint + R/G/V/B moves? ^dt-q-sprint
**Andy's answer:** Take them off Sprint + key (rebind the kept ones or cut them) ^dt-q-nosprint
In `DarktidePower.onKey`, `isSprinting()` intercepts R, G, V, and B before your core moves—so sprinting into a fight casts Geyser, Surf, Strangling Lift, or Devouring Pit instead of Dark Strike, Crescent, Undertow, or Black Tide.
- (*) **Take them off Sprint + key (rebind the kept ones or cut them)** ^dt-q-nosprint
  R, G, V, and B always fire your core moves even while sprinting. Any kept extras move to deliberate inputs or a wheel.
- ( ) **Keep Sprint + R/G/V/B as-is** ^dt-q-keep-sprint
  Leave sprint variants on R/G/V/B.

## Clip fixes and additions

### Bugs seen in the clip
- [x] **Fix 3D hair clipping into first-person FOV** `S` ^dt-fix-hair
  In the clip, dark hair polygons repeatedly block the screen during swings and movement. `IhgHair.draw()` (in Kingdoms' `IhgMcaHairMixin`) only checks `model.head.visible`, not whether First-person Model is drawing the local player's camera body.
  For us: Skip drawing Immersive Hair Growth 3D hair on the local player's own first-person camera body (`FirstPersonCompat.isCameraBody` / first-person self when not in a preview screen).
  Notes:
- [x] **Fix first-person sword model orientation and swing** `M` ^dt-fix-sword
  In the clip, the blade sticks awkwardly into the view and doesn't swing cleanly. `tide_blade` uses plain `minecraft:item/handheld` display transforms with `combo_sword` animations, and `DarktidePose` applies third-person arm poses over first-person attacks.
  For us: Give `tide_blade` (and conjured daggers) proper first-person and third-person display transforms, ensure katana/tide blade swings align cleanly with Combo Clash and First-person Model, and stop `DarktidePose` from overriding normal attack swings.
  Notes: the vanilla spear seems to STILL be doing something similar after multiple attempts at fixes
- [x] **Unify conjured weapon and form-swap into the Tab toolbelt wheel** `M` ^dt-fix-arms-wheel
  Replaces the split between `Tap X` (`DarktideBlade`, katana only) and `Sneak + C` (`DarktideTide.cycleArms`, Ascended + real Balkon blade only). Spawn the conjured weapon, then use the Tab wheel to switch between Katana, Twin Daggers, Tide Fists, or Dismiss (and Tab tap to quick-swap forms mid-combo).
  For us: Extend `Toolbelt` / `ToolbeltScreen` with Darktide form slices when a Darktide weapon is active, keeping `SwapString` combo continuity.
  Notes:
- [x] **Stop Sprint + R/G/V/B from hijacking core moves** `S` ^dt-fix-sprint-misfire
  Right now sprinting while pressing R/G/V/B fires Geyser, Surf, Strangling Lift, or Devouring Pit instead of Dark Strike, Crescent, Undertow, or Black Tide.
  For us: Remove the `isSprinting()` intercept from `DarktidePower.onKey` so core moves always respond reliably in combat.
  Notes:

### Suggested additions
- [x] **Dedicated conjured Tide Daggers and Tide Fists items** `M` ^dt-add-dagger-item
  Instead of depending on Balkon's `weaponmod:knife.<tier>`, give Darktide its own conjured twin dagger and tide fist forms with custom models/display transforms and full `DarktideEdge` Mastery scaling.
  For us: Add `jaymospowers:tide_dagger` (and optional fist visuals) in `DarktideBlade`, recognized by `DarktideWeapons.isKnife` even without WeaponMod.
  Notes: use the models with the tide recolor
- [ ] **Keep conjured weapon out until dismissed** `S` ^dt-add-blade-stay
  Currently `tide_blade` dissolves after 15 seconds idle or the instant you scroll off the hotbar slot, forcing constant re-summoning.
  For us: Keep the conjured weapon active until dismissed via the wheel/key (still marked `Summoned` so it can't be dropped or stored).
  Notes:
- [x] **Show active weapon form and updated controls on HUD / H menu** `S` ^dt-add-hud-clean
  Make it obvious which form you're in (Katana / Daggers / Fists) and ensure the H-menu `KeyGuide` matches the cleaned-up controls.
  For us: Add a form indicator to `DarktideHud` and update `KeyGuide` entries for Darktide.
  Notes: and they should all use their respective stances. use the weapon mod models, he should also get a conjured trident after using the ultimate, it goes away when dismissed, or idle or scrolled. they should never be shown holstered. same with arsenal. if he stashes it, he will pull it when ready.

## Current core combat (tick to keep, untick to cut)

### Guard and main abilities (F, R, G, V, B, X)
- [x] **Darktide Guard, Parry, Riposte and Reflect (Hold F)** `S` ^dt-guard
  Blocks 75% front melee/projectiles (50% starter) for Flow; first 8 ticks parry (0 dmg, +8 Flow, empowers next R, counts toward 40 parries to Ascend); katana parry triggers a stun + riposte slash; blade guard reflects projectiles back at shooters.
  Notes:
- [x] **R: Dark Strike (Hold to charge)** `S` ^dt-r-strike
  Overhead charged slash (1×–1.5× weapon damage, 2.5× when parry-empowered for 25 Flow), or charged bare-fist punch (2–10 dmg).
  Notes: make this darktide's strong attack instead, so R is freed.
- [x] **R (Ascended Knives): Pounce** `S` ^dt-r-pounce
  Hold to aim, release to leap onto an enemy's back; delivers 3 rapid stabs if the target is a crippled humanoid.
  Notes: same, new strong attack functionality
- [x] **G (Katana): Crescent** `S` ^dt-g-crescent
  120° aimed slash (15 Flow, up to 5 targets); low aim cripples/dismembers legs, mid arms, high head. Auto-draws `tide_blade` if unarmed.
  Notes: directional blockable.
- [x] **G (Knife): Ink Cross** `S` ^dt-g-inkcross
  Crossing knife slash (10 Flow) that slows and cripples.
  Notes:
- [x] **G (Ascended Knives): Fang Barrage** `S` ^dt-g-barrage
  Hold for rapid alternating knife slashes (40 Flow) that hold and stun the target.
  Notes:
- [x] **V: Undertow and Step-to-Foe** `S` ^dt-v-undertow
  Sink into water or shadow and surface up to 12–18 blocks away (15 Flow), damaging and launching foes on exit. Aimed/locked onto a foe, falls back into a pool and surfaces at their face/back/overhead with a 1s riposte window. Spring Tide drags nearby foes under; works through ally Arsenal rifts.
  Notes: move this to R
- [x] **B (Katana / Unarmed): Black Tide** `S` ^dt-b-blacktide
  Rolling 16-block wave of dark water (40 Flow, 15s CD) dealing 12 damage, slowing and pushing; Ascended leaves an Undertow puddle; Spring Tide enlarges it.
  Notes: move to V
- [x] **B (Ascended Knives): Riptide Dash and Flurry** `S` ^dt-b-riptide
  5-block dash spending dodge feathers + 30 Flow (instant reset on hit); holding R during dash triggers an 8-hit flurry that refunds feathers.
  Notes:
- [ ] **X (Tap): Conjure Tide Blade** `S` ^dt-x-blade
  Draws `jaymospowers:tide_blade` (katana only) with empty hands; dismisses on tap. Candidate to merge into the Toolbelt wheel system.
  Notes:
- [x] **X (Hold, Katana): Gedan: Stillwater** `M` ^dt-x-gedan
  Roots you in a growing field (60s CD); incoming hits auto-parry and cycle kendo stances (+1 slash each); releasing sinks and slashes up to 8 foes in range, detonating Ink Marks in murky AoE bursts.
  Notes: B
- [x] **Sneak + X (Katana): Water Needles** `S` ^dt-sneak-x-needles
  Tap fires a 5-needle volley at lock-on/crosshair (10 Flow); hold keeps a ring up that fires a needle on every melee swing (2 Flow each).
  Notes: just x now, https://www.curseforge.com/minecraft-bedrock/addons/avatar-addon-vanilla-addon-1 we can use the earthbending shrapnel models and open another list for other ways we can apply that. we'll make a list like this after that to refine and polish every power.

### Stylish combat and weapon passives
- [x] **Ink Marks and Sheathe Detonation** `S` ^dt-marks
  Normal katana combo hits (and Maelstrom Trident hits) stack up to 6 Ink Marks (35% of each blow); raising Guard (`F`) detonates all marks within 16 blocks sequentially; Gedan bursts them in murky AoE.
  Notes: guard and left click should do this detonation right click should stay kick
- [x] **Mirror Shade (Ascended, high Flourish meter)** `S` ^dt-mirror
  Holding the Flourish meter at its top two tiers for 5 seconds summons a dark copy beside you that echoes every melee hit 8 ticks later for 40% damage.
  Notes: also does your taunts and emotes
- [x] **Darktide Edge (Mastery scaling and low wear)** `S` ^dt-edge
  All katanas, knives, `tide_blade`, and tridents scale evenly from Wood to Netherite with Mastery rank and take only 25% durability wear.
  Notes: trident starts at default, and increases 5x, and has all enchantments to feel stronger always
- [x] **Bonus Dodge Feathers and Evasion Flow** `S` ^dt-dodges
  +12 golden half-feathers (2 extra dodges); dodging close to an incoming attack or projectile grants +10 Flow and an ink trail.
  Notes:
- [x] **Leg Hits and Crippling** `S` ^dt-cripple
  Low-aimed hits and G moves cripple humanoids (mobs drop flat and crawl; players are forced prone).
  Notes: new bind but yes

## Resource, corruption, ultimates and shade (tick to keep, untick to cut)

- [x] **Flow (0-100) and Tide Levels (Ebb / High / Spring)** `S` ^dt-flow-tide
  Regens passively (+1/s base, +2–4/s in water/dark/night, +8 parry, +10 evasion). High Tide (50+): +25% reach. Spring Tide (100): empowers next Black Tide, Crescent, or Undertow.
  Notes: high tide and low tide, as ill rename it, should depend with moon phases realistically rather than arbritraily swapping on screen.
- [x] **Water Breathing, Wet Speed and Darkness/Wet Damage Scaling** `S` ^dt-dark-wet-passive
  Never drown; +20% move speed when wet plus Dolphin's Grace swimming; +25% damage in dark (light <= 3), -20% in bright light (>= 12), +25% when wet or in rain.
  Notes:
- [x] **Drowned Dark Corruption and Conduit Cure** `S` ^dt-drowned-dark
  Darktide starts corrupted (enabling Drown/Necromancy); 60 seconds of Conduit Power cures it until next nightfall (cured + Ascended swaps Z to Veil).
  Notes: no more darktide ascension, the power should be awakened from negative alignment, and there is no cure
- [x] **Night Shade Rebirth (candidate to review or cut)** `S` ^dt-shade
  Dying at night revives you once as a shadow (10 HP) until next nightfall, but stepping into sunlight burns you to `shadow_ash` and destroys your entire inventory.
  Notes: you should last 10s with an extreme washout blinding pov from the sun while in daylight, getting to shade or water will save you, and you can become tangible again by absorbing all your held souls, at least 3, having more than 3 still takes them all, but you revive.
- [x] **C (Corrupted, pre-Ascension): Drown** `S` ^dt-c-drown
  Creates a 6-block water sphere around target/point for 4 seconds (45s CD) with a push-in cinematic.
  Notes: only activated with high 70% flourish
- [x] **C (Hold, Ascended): Maelstrom Dome and Trident Mode** `M` ^dt-c-maelstrom
  12-block water dome for 10s (2 min CD): you swim/fly with full Flow while foes are trapped, blinded, and drowned, crashing for 16 dmg. Afterwards enters Maelstrom Mode (20s, +3s/hit up to 60s) with an all-enchanted Trident that applies Ink Marks.
  Notes: locked until past 90%, similarly lock arsenal ultimates
- [ ] **Z (Cured + Ascended): Veil Stealth** `S` ^dt-z-veil
  Toggle (2 Flow/s): shrinks mob detection range to 6 blocks in dark / 12 in light and hides your nameplate in dark.
  Notes: put any overlapped bind on z instead, darktide nameplate should be hidden passively
- [ ] **Sneak + C (Ascended): Tide Arms Cycle (recommended to replace)** `S` ^dt-sneak-c-arms
  Cycles a real Balkon blade between Katana, Twin Daggers, and Tide Fists (4th hit launches into Air Combo). Recommended to cut if we move form-swapping onto the Tab toolbelt wheel.
  Notes:

## Shadow necromancy and army (tick to keep, untick to cut)

- [x] **Shadow Harvest (Hold Z on corpse) and Auto-Take on Kill** `S` ^dt-necro-harvest
  Kills auto-harvest normal mobs into your shadow bank (max 15); villagers and >=100 HP bosses must be harvested from their Kitchen corpse with Z held (with a roll for great ones).
  Notes:
- [x] **Raise Shadows (Tap C, Corrupted) and Stamina Upkeep** `S` ^dt-necro-raise
  Raises your chosen wave (1 pre-ascension, 3–5 ascended) that follow and fight until corruption lifts; drains stamina feathers while active; shadows that die are lost permanently.
  Notes:
- [x] **Soul Menu (Sprint + Z)** `S` ^dt-necro-menu
  UI to view stored shadows, name them, set orders and temper, fuse duplicates, and configure up to 3 summon waves.
  Notes: sneak Z instead
- [x] **Shadow Orders and Guard Bond (Sneak + Z)** `S` ^dt-necro-orders
  Send risen shadows at crosshair target, call to heel (double-tap sinks all), or bond a shadow onto a villager/player/pet to pop out when they're hurt.
  Notes: tap z
- [x] **Army Extras (Ranks, Gear, Spoils, Last Breath, Casters)** `S` ^dt-necro-army-extras
  Shadows rank up with kills (+HP/dmg/armor), wear handed gear (`Sneak + Use`), teleport loot to you, blind nearby foes on death, and witch/evoker shadows heal or summon friendly vexes.
  Notes:

## Awakening and sea extras — prime candidates to cut or rebind

### Sprint + R/G/V/B (currently hijacks core moves when sprinting)
- [x] **Sprint + R: Geyser** `S` ^dt-sprint-r-geyser
  Water erupts under target (or yourself for a fall-safe launch), drawing from nearby water, carried vessels, or Flow.
  Notes: place on a free key or shift + key
- [x] **Sprint + G: Surf** `S` ^dt-sprint-g-surf
  Toggle riding a crest of dark water over land/water, knocking foes aside.
  Notes: it should be sprint + hold space once unlocked.
- [x] **Sprint + V: Strangling Lift** `S` ^dt-sprint-v-lift
  Lifts a target 2.5 blocks with shadow choke for 3s (20 Flow, 15s CD) and silences their powers/spells.
  Notes: place on a free key or shift + undertow key if free
- [x] **Sprint + B: Devouring Pit** `S` ^dt-sprint-b-pit
  Opens a shadow pit where you look (25 Flow, 20s CD) that drags, blinds, and gnaws foes for 4s (8s in full dark).
  Notes: free key or shift, maybe place all shadow abilities on shift + key and water on tap or holds?
- [x] **Water Vessels (Bottles / Waterskins / Buckets)** `S` ^dt-vessels
  Feeds Surf and Geyser over dry land from water bottles, Kitchen waterskins, or buckets before spending Flow. Only needed if Surf or Geyser stay.
  Notes: waterskins should be worn as baubles and the water should come from it visibly

### Sneak + R/G/V/B/Z (sea-bender extras)
- [x] **Sneak + R (Trident): Trident Jab** `S` ^dt-sneak-r-jab
  Three quick trident jabs that open a bleeding cut (6 Flow).
  Notes: should be the last hit in a 4 hit combo
- [x] **Sneak + G (Hold): Water Beam** `S` ^dt-sneak-g-beam
  Held 18-block water beam on a separate action-bar gauge that pushes and damages. Overlaps with Water Needles and Black Tide.
  Notes: maybe fists' strong attack?
- [x] **Sneak + V: Water Dome** `S` ^dt-sneak-v-dome
  Summons a projectile-blocking water dome (shared with sea aliens). Overlaps with Guard reflect and Maelstrom dome.
  Notes: free key or remove
- [x] **Sneak + B: Whirlpool** `S` ^dt-sneak-b-whirlpool
  Summons a whirlpool dragging mobs and items inward (shared with sea aliens). Overlaps with Devouring Pit and Black Tide.
  Notes: remove
- [x] **Sneak + Z (in water): Shoal and Trident Sea Passives** `S` ^dt-sneak-z-shoal
  Fish and dolphins fight for you; holding a trident turns nearby drowned to your side; thrown tridents under open sky call down lightning.
  Notes: these can allbe passives
