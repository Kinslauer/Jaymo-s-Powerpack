---
type: picklist
source: Devil May Cry (Dante's styles, Ebony & Ivory, Rebellion/DSD, Royal Guard, Trickster, Devil Trigger) -> Pocket Arsenal
url:
licence: Capcom IP · verdict: ideas only (built from scratch on our own Arsenal & fight classes)
status: waiting-for-picks
created: 2026-12-31
tags: [inbox, picklist, arsenal, combat, dmc]
---

# Dante (DMC) -> Pocket Arsenal pick-list

Pocket Arsenal already shares Dante's core skeleton: four stances (`ArsenalLeaning`: Close / Far / Footwork / Guard), twin Void Flintlocks (`ArsenalFlintlock`), Prop Shredder (`ArsenalClose`), Rift Step & Quick Feet (`ArsenalFootwork`), Royal Guard & Release (`ArsenalGuard`), Attendant Blades (`ArsenalWing`), the 4-slot Rift Rack (`ArsenalRack`), and the universal combat core's launchers, plunges, and Enemy Step (`AirFight`).

Everything below is **ideas only**—Dante's remaining signature moves and style mechanics adapted to our own Arsenal and Void Arsenal classes. Tick what you want built, add notes on any row, and answer the three quick setup questions.

## Questions

### How should new stance moves trigger? ^dmc-q-input
`ArsenalFootwork` already uses `S + F` for Back Step and `ArsenalClose` uses `F + left/right click` for throw and Prop Shredder.
- (*) **Context & directional F inside each stance (like DMC's direction + Style)** ^dmc-q-dir-f
  No new keybinds: air + F triggers air moves (like Rain Storm), forward/back + F triggers ground moves (like Honeycomb Fire or Royal Revenge), and F + click stays for Close moves.
- ( ) **Add a dedicated Stance Special key** ^dmc-q-newkey
  Keeps F strictly for basic stance action / guard and puts the new Dante moves on a separate rebindable key.
- ( ) **Automatic air moves on F, ground moves on directional + F** ^dmc-q-mix
  Mid-air F with flintlocks automatically starts Rain Storm, while ground specials use forward/back + F or F + click.

### Who gets the Void Flintlock gun-kata moves (Rain Storm, Twosome Time, Honeycomb Fire)? ^dmc-q-flintlock
Right now, Far stance pulls the twin Void Flintlocks on Reach for any Arsenal user (`ArsenalFlintlock#pairFor`), while Void Arsenal (corrupted) adds its damage multiplier and void visuals.
- (*) **Any Arsenal in Far stance** ^dmc-q-any-far
  Works as soon as you hold the flintlocks in Far stance; Void Arsenal keeps its extra corruption damage and deeper void FX.
- ( ) **Void Arsenal (corrupted) only** ^dmc-q-void-only
  Keeps the twin-pistol gun-kata moves exclusive to the corrupted Void Armory path.

### Should Arsenal get a Devil Trigger-style Overdrive state? ^dmc-q-dt
Arsenal already has `Flourish` gating ultimates (`HundredBlades`, `ArsenalSeal`) at 90%+.
- (*) **Yes — timed Rift Overdrive fueled by Flourish** ^dmc-q-overdrive
  High Flourish lets you ignite a timed Overdrive (regen, faster cadence, empowered stance moves, rift wings/aura) without replacing Hundred Blades or Rift Seal.
- ( ) **Passive Flourish rank perks only (no toggle form)** ^dmc-q-passive
  Climbing Flourish automatically buffs stance moves and fire rate without a separate transformation state.
- ( ) **Skip Devil Trigger — focus purely on the stance moves** ^dmc-q-no-dt
  Keep Arsenal focused on weapon-swapping, stances, and existing ultimates.

## Far stance (Gunslinger — Void Flintlocks & ranged)

- [ ] **Rain Storm (overhead flintlock spin)** `M` ^dmc-rain-storm
  Hold F (or fire) while airborne with twin Void Flintlocks: you flip upside-down and spin in place, raining a vertical hail of void balls straight down onto enemies below while slowing your fall and letting you steer slightly with WASD.
  For us: Airborne channel in `ArsenalFar` / `ArsenalFlintlock` firing rapid downward `LeadShot` volleys with a spinning inverted player pose and `MagicFx.VOID` spiral trails.
  Notes:

- [ ] **Honeycomb Fire (rapid crossed-pistol stream)** `M` ^dmc-honeycomb
  Forward + F (or rapid-tap F) on the ground in Far with twin flintlocks: cross both pistols in front of you and unload a furious straight stream of void shots into one target, melting single-target HP and building Flourish fast.
  For us: Channeled rapid-fire burst in `ArsenalFar` / `ArsenalFlintlock` spending Feathers per volley with light stun/stagger on lesser mobs.
  Notes:

- [ ] **Twosome Time (two-direction split fire)** `M` ^dmc-twosome
  While firing twin flintlocks in Far, your main hand shoots where you aim while your off-hand automatically tracks and fires at a second nearby enemy to your flank or behind you.
  For us: Secondary target scan in `ArsenalFlintlock.Flintlock#fire` when dual-wielding in Far, firing a second `LeadShot` with an off-hand split-aim pose.
  Notes:

- [ ] **Fireworks (360° crowd-clear spin)** `S` ^dmc-fireworks
  Ground spin in Far with flintlocks, shotgun, or crossbow: whirl once and blast shots outward in a full circle, knocking back surrounding mobs to make breathing room.
  For us: Radial `LeadShot` / knockback pulse in `ArsenalFar` with `MagicFx.ring` and a quick spin pose.
  Notes:

- [ ] **Gun Stinger (sliding point-blank blast)** `S` ^dmc-gun-stinger
  Forward dash + fire in Far: slide rapidly into a foe and loose a point-blank shockwave shot that sends them flying backward.
  For us: `DashBlow` hook for ranged weapons in `ArsenalFar`, firing a short-range high-shove `LeadShot` burst.
  Notes:

- [ ] **Reconnect Air Guns juggle hover** `S` ^dmc-air-guns-fix
  `ArsenalAirGuns` is currently dormant after the combat rebuild swapped `AirCombo` for `AirFight`. Reconnect it so shooting flintlocks or bows mid-air holds you up for up to 4 shots and keeps launched foes juggled.
  For us: Wire `ArsenalAirGuns` into `AirFight` so shots apply brief lift and aerial juggle knockback.
  Notes:

- [ ] **Cluster Volley (overhead mortar rain on Cannon Battery)** `S` ^dmc-cluster
  Like Kalina Ann's Cluster Bomb: sneaking while releasing `ArsenalCannons` lobs the shells high into an arc that splits overhead into smaller explosive micro-shells across a wide area.
  For us: Alternate high-arc split mode in `ArsenalCannons` / `RiftCannonball`.
  Notes:

## Close stance (Swordmaster — blades & melee)

- [ ] **Drive & Over Drive (ranged sword shockwave)** `M` ^dmc-drive
  Charge a Close-stance slash (or Sneak + F + right-click with a blade) to send a crescent wave of portal/void energy skimming along the ground through a line of foes; tapping attack again at release sends two quick follow-up waves (Over Drive).
  For us: Ground-skimming crescent wave in `ArsenalClose` scaling with `Hold` charge, drawn with `MagicFx` ribbons/motes.
  Notes:

- [ ] **Million Stab (rapid thrust flurry out of Rift Lunge)** `M` ^dmc-million-stab
  Tapping attack repeatedly right as your Rift Lunge (`ArsenalFootwork#riftLunge`) lands unleashes a high-speed flurry of piercing thrusts that pin the target in place before a heavy knockback finisher.
  For us: Multi-hit follow-up channel in `ArsenalClose` chained directly off `DashBlow` / Rift Lunge.
  Notes:

- [ ] **Round Trip (hovering boomerang blade)** `M` ^dmc-round-trip
  Re-enable and upgrade `ArsenalClose` F + left-click throw so any Close-stance blade can be hurled spinning forward; it hovers in place grinding nearby foes for a couple seconds—leaving your hands free for flintlocks or another weapon—before rifting back to your hand.
  For us: Re-enable `ArsenalClose#throwsOnTap` on `ThrownWeapon` with a short spinning-hover damage phase before `summonHome`.
  Notes:

- [ ] **Dance Macabre (choreographed multi-hit combo)** `L` ^dmc-dance-macabre
  A flashy Close-stance melee chain (forward + F + attack) weaving dashes, rapid slashes, and a heavy bat-swing launch finisher—huge Flourish gain, cancellable mid-chain with a Footwork step or dodge.
  For us: Multi-beat combo sequence in `ArsenalClose` driving `Swing` / `BodyRig` clips.
  Notes:

- [ ] **Helm Breaker rift slam (empowered aerial plunge)** `S` ^dmc-helm-breaker
  In Close stance, landing `AirFight`'s plunge attack rips a small rift shockwave on impact that pops nearby mobs upward for follow-up juggles.
  For us: `AirFight#isPlunge` landing hook in `ArsenalClose` with `MagicFx.ring` and upward `Knock`.
  Notes:

- [ ] **Real Impact (charged gauntlet uppercut)** `M` ^dmc-real-impact
  With bare hands or the `GlassGauntlet` in Close stance, a full-charged blow unleashes a multi-hit rising uppercut that launches both you and the foe skyward with a heavy void burst.
  For us: `FistArt` / `GlassGauntlet` charged-hit hook in `ArsenalClose`.
  Notes:

## Footwork stance (Trickster — mobility & evasion)

- [ ] **Sky Star (mid-air horizontal rift dash)** `S` ^dmc-sky-star
  While airborne in Footwork, tapping Dodge triggers a crisp horizontal rift dash with i-frames (2 charges when ascended), separate from the targeted Rift Step on F.
  For us: Hook `ArsenalFootwork` into `Dodge#canAirDash` with `ArsenalBlinks.rifts` slit visuals.
  Notes:

- [ ] **Mustang Vault (springboard over enemies mid-dash)** `S` ^dmc-mustang
  Dashing straight into an enemy in Footwork vaults cleanly over their shoulders with i-frames and a small upward pop, putting you behind them ready to slash or Rain Storm down.
  For us: Entity contact check during `Dodge` in `ArsenalFootwork`, flipping you over the target's hitbox.
  Notes:

- [ ] **Wall Hike (vertical wall kick-off)** `S` ^dmc-wall-hike
  Running or dashing into a vertical wall in Footwork lets you kick straight upward off it for instant height—great for setting up Rain Storm or Helm Breaker without needing a launcher.
  For us: Footwork vertical wall-kick hook (reusing `Ledge` / wall-contact checks), resetting on ground or Enemy Step.
  Notes:

- [ ] **Instant Air Trick cancel** `S` ^dmc-air-trick-cancel
  Let Footwork's Rift Step (F) cancel recovery frames on any Arsenal move (Prop Shredder, Million Stab, Cannon recoil, heavy swings) so you can snap right onto a knocked-back foe to keep the combo alive.
  For us: Allow `ArsenalFootwork#step` to interrupt active `Swing` and `ArsenalClose` recovery.
  Notes:

## Guard stance (Royal Guard — defense & counter)

- [ ] **Royal Revenge (automatic counter-slash stance)** `M` ^dmc-royal-revenge
  Spend stored Rift Guard energy with Back + F to enter a brief counter-ready stance: the next attack that hits you is negated and instantly answered by a rift-slash counter (safer than timed Release, costs stored meter).
  For us: Alternate counter window in `ArsenalGuard` consuming `State#stored` on hit.
  Notes:

- [ ] **Air Guard & Air Release** `S` ^dmc-air-guard
  Allow Rift Arms (`ArsenalGuard`) to be raised and released in mid-air, briefly halting your fall on a successful block or parry so you can Royal Guard airborne attacks and stay in the sky.
  For us: Permit `ArsenalGuard` mid-air with a brief zero-gravity tick on `warp` / `parry`.
  Notes:

- [ ] **Dreadnaught (full-meter Rift Armour)** `M` ^dmc-dreadnaught
  At max stored Rift Guard energy (40/40), hold Sneak + F to wrap yourself in dark rift plates for a few seconds—immune to knockback and flinching with heavy damage reduction while the stored meter drains.
  For us: Timed armored state in `ArsenalGuard` draining `State#stored`, drawn with `ArsenalAura` / void plate overlay.
  Notes:

## Overdrive, Swords Formation & Sin-style finishers

- [ ] **Rift Overdrive (Devil Trigger state)** `L` ^dmc-devil-trigger
  Spend high Flourish to ignite a timed Rift Overdrive: glowing rift wings/aura, steady health regen, faster attack and fire cadence, extra Sky Star charge, and empowered stance moves.
  For us: Timed Overdrive state on `ArsenalPower` tied to `Flourish`, syncing wings/aura on client and boosting `ArsenalLeaning` stances.
  Notes:

- [ ] **Quadruple S (free brief Overdrive bursts at 90%+ Flourish)** `S` ^dmc-quad-s
  While Flourish is at 90%+, tapping Overdrive lets you flash into Rift Overdrive for 4 seconds and drop out cleanly without draining your meter—rewarding aggressive, stylish play.
  For us: Grace-window toggle on `ArsenalPower` Overdrive when `Flourish` is above 90%.
  Notes:

- [ ] **Swords Formation (stance-shaped Attendant Blades)** `M` ^dmc-swords-formation
  Like Devil Sword Dante's Swords Formation: your `ArsenalWing` Attendant Blades automatically shift behavior to match your active stance—Close adds follow-up slashes to every swing, Far auto-fires intercept shots, Footwork grants an extra step/air-dash, and Guard forms a passive blade-shield that trims incoming hits.
  For us: Stance-aware passive modes in `ArsenalWing` reading `ArsenalLeaning.of(player)`.
  Notes:

- [ ] **Sin-style Void finisher: Luce or Demolition** `L` ^dmc-judgment
  An alternate high-Flourish Void Arsenal spectacle: either **Luce** (channel sweeping void beams from rift wings behind you) or **Demolition** (rift-grab a single foe and implode them from within).
  For us: New high-rank Void move alongside `ArsenalSeal` / `HeavensArmoury` (note which one you prefer in Notes).
  Notes:

## Already ours

These Dante mechanics are already built in Pocket Arsenal or the universal combat core, so they aren't repeated above:
- **Four Stances (`ArsenalLeaning`)**: Close (Swordmaster), Far (Gunslinger), Footwork (Trickster), Guard (Royal Guard) with stance-switch flash, poses, and shouted hail.
- **Prop Shredder (`ArsenalClose`)**: F + right-click spins any non-relic blade in front of you, lifting and grinding foes before flinging them off.
- **Twin Void Flintlocks & Charged Shots (`ArsenalFlintlock`, `ArsenalFar`)**: Ebony & Ivory equivalent—dual pistols out of the rift, infinite portal ammo in Far, hold-to-charge TNT-sized blast.
- **Air Trick / Rift Step & Back Step (`ArsenalFootwork`)**: F teleports over a locked foe's head (with linger + one-time confuse stun) or ahead; S + F teleports backward; Quick Feet gives 3 rapid dodges on Alt.
- **Stinger-style Rift Lunge (`ArsenalFootwork#riftLunge`)**: Attacking out of a forward dash steps through a rift into the foe.
- **Royal Guard, Royal Release & Red Sliver (`ArsenalGuard`)**: Rift Arms block/parry everything, store absorbed damage, release it on Sneak/Sprint + F timed with impact, and sever arms or void-swallow mobs on the 2-tick red sliver.
- **Summoned Swords (`ArsenalWing`, `ArsenalWingMoves`)**: Attendant Blades with formations, Closing Ring, Whirl, and Step-to-Blade.
- **Weapon Switching (`ArsenalRack`)**: 4-slot rift rack (2 close, 2 ranged) for instant mid-combo swaps.
- **High Time, Air Combos, Plunge & Enemy Step (`AirFight`, `EnemyStepClient`)**: Already part of the universal combat core.
