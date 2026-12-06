---
type: picklist
source: TACZ Overhaul + Warfield shader (M1k3hh)
url: https://www.curseforge.com/minecraft/mc-mods/tacz-overhaul · https://www.curseforge.com/minecraft/shaders/warfield
licence: TACZ Overhaul All Rights Reserved (M1k3hh) · Warfield All Rights Reserved (M1k3hh) · verdict: ideas only (cannot port ARR code/shader without permission)
status: picked
page: https://claude.ai/artifact/LcZ9Ds7MP6QVcuw4YHgDZB (db picks/andy)
created: 2026-12-04
tags: [inbox, picklist, tacz, shaders, visuals]
picked: 2026-12-05
---

# TACZ Overhaul and Warfield pick-list

Verdict up front: **neither can be ported as code or edited files.** Both **TACZ Overhaul** (Forge 1.20.1) and **Warfield** (`Warfield 1.0.zip`, shaderpack targeting 1.20.1 Iris/Oculus) are **All Rights Reserved** by **M1k3hh**, with no public source repository, so per our rules (`docs/AI-HANDBOOK.md` §6) we cannot copy or port their code or modify the shader without written permission from M1k3hh.

Good news though: **half of TACZ Overhaul is already in our 26.3 pack** (`First-person Model` + `TaczFirstPerson`, `Interactic Renewed`, `GunHandling`, `GunLasers`, `GunGear`, and our `client/mixin/tacz/*` mixins). Below are the remaining ideas we can build cleanly from scratch on our own 26.3 classes, plus an option to check whether `Warfield` can be added untouched by CurseForge ID as an optional shader alongside `Complementary Unbound`.

## Questions

### How should we handle the Warfield shader? ^wf-handling
**Andy's answer:** I have / will get permission from M1k3hh to port TACZ Overhaul & Warfield ^wf-permission (note: we have permission)
Warfield is All Rights Reserved (1.20.1 shaderpack) and our pack ships `Complementary Unbound r5.9.3` (26.3 + Distant Horizons compatible) as default. Warfield's gun-wear shader feature also relies on Forge 1.20.1 TACZ Overhaul hooks that don't exist in 26.3 TaCZ: Refabricated.
- (*) **Skip Warfield and build our own shader-agnostic gun visuals (wear, rain drips, dynamic flashlight) that work with Complementary Unbound & Low-End Mode** ^wf-native
  Works for every player on 26.3 (with Complementary Unbound, Distant Horizons, or Low-End Mode) and avoids ARR / 1.20.1 shader-compilation breakage.
- ( ) **Test adding Warfield untouched via CurseForge ID as an optional shader choice (only if M1k3hh's CF page allows modpacks)** ^wf-optional
  Never copied or edited; added to `packShaderPacks` by CF project/file ID if allowed, keeping Complementary Unbound as default. Still needs a 26.3 Iris compile test.
- ( ) **I have / will get permission from M1k3hh to port TACZ Overhaul & Warfield** ^wf-permission
  Hold off on ideas-only remakes until you confirm permission and attach the files.

## TACZ Overhaul (ideas only — original 26.3 remakes)

- [ ] **Scope depth-of-field / outer-rim blur while ADS** `M` ^to-scope-dof
  Smoothly blurs the peripheral view outside the optic ring while aiming down a magnified TaCZ scope, easing in and out with ADS progress.
  For us: our own lightweight post-effect / HUD vignette-blur hooked into `GunHandling.aimingDownSights()` with a clean Iris/Sodium-safe path (and automatic fallback in Low-End Mode).
  Notes:

- [ ] **Simulated PiP-style magnified scope lens** `L` ^to-pip-scope
  Keeps the outer screen closer to normal FOV while magnifying inside the optic window so scopes feel like real glass rather than zooming the whole monitor.
  For us: high-effort custom render pass hooked into `client/mixin/tacz/`; needs careful testing with 26.3 Iris + Sodium and TaCZ: Refabricated's optic stencil/overlay.
  Notes:

- [ ] **Persistent bullet impact cracks & progressive block damage** `M` ^to-block-damage
  Bullets leave visible cracks/scorch chips on struck blocks and progressively break fragile blocks (glass, planks, thin stone, lights) after repeated hits instead of vanishing immediately.
  For us: server-tracked hit wear on `TaczGuns` / `FutureGuns` bullet impacts synced to clients as block-crack overlays and chip particles (respecting Kingdoms wards/protection where needed).
  Notes:

- [ ] **Firearm wear & barrel heat visuals** `M` ^to-gun-wear
  Guns show progressive grime/wear from heavy use and emit faint heat shimmer/smoke wisps from the barrel after sustained bursts (no Warfield shader required).
  For us: track wear/heat on future guns in `TaczGuns` / `GunGear` and render barrel smoke particles + optional tooltip wear state on `GunHandling`.
  Notes:

## Warfield visual ideas (shader-agnostic 26.3 remakes)

- [ ] **Wet-gun rain & water drip effects** `S` ^wf-wet-gun
  Held firearms shed small water droplets and mist streaks while walking in rain or right after leaving water.
  For us: client-side particle/sheen pass on `GunHandling` when `TaczFirstPerson.holdingGun()` is true and the player is wet or in rain — works under Complementary Unbound and without shaders.
  Notes:

- [ ] **Gun-mounted tactical flashlight via LambDynamicLights** `S` ^wf-gun-light
  Firearms fitted with a tactical light or laser emit real dynamic light forward downrange when held or aimed.
  For us: hook `GunLasers` / `TaczGuns` attachments into our pack's existing `LambDynamicLights` (`build.gradle`) and `Illuminated` cone style, matching the pack's flashlight feel.
  Notes:

## Already ours

- **First-person body rendering:** already shipped via `First-person Model` (`build.gradle`) with our `client/armory/TaczFirstPerson.java` integration for TaCZ guns.
- **Physical item drops & manual pickup:** already shipped via `Interactic Renewed` (`build.gradle`, items lie flat with resting orientations, right-click pickup, throw on hold-Q, `GroundTooltip` & `PickupSettings`).
- **Gun handling, recoil, muzzle flash, lasers, magazines, and future-only gating:** already built in `GunHandling`, `GunLasers`, `GunGear`, `TaczGuns`, `FutureGuns`, `TaczHiddenJei`, and `client/mixin/tacz/*`.
- **Default 26.3 shader pack:** `Complementary Unbound r5.9.3` (Iris + Distant Horizons compatible, `ShaderPreset`).

- 2026-12-06: Andy asked for the magazine and ammo mechanics; written up with open questions in `Inbox/tacz-overhaul-magazines.md`.
