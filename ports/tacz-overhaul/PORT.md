# TaCZ Overhaul, ported to Fabric 26.3

**Original:** TaCZ Overhaul 2.1 by M1k3hh, for Forge 1.20.1.
**Licence:** All Rights Reserved. Andy has M1k3hh's permission to port it and ship it in Jaymo's pack. The port stays
All Rights Reserved and credits M1k3hh. It is not relicensed and is shipped only inside the pack.

**Runs on:** TaCZ: Refabricated 0.8.5-beta1+fabric26.3 (Modrinth `3BP2Kc1r`, mod id `tacz`), which is the version the
pack ships.

**Builds:** `ports/tacz-overhaul` is its own Loom project. The root build runs it (`buildTaczOverhaul`) and puts
`tacz-overhaul-<mod_version>.jar` into the pack wherever the other ports go. Build it alone with
`gradle build -p ports/tacz-overhaul`. On the home PC the output goes to `E:/tacz-overhaul-port-build`.

## How it was made

The source was recovered from the original jar with Vineflower. Forge 1.20.1 member names were joined to Mojang's names
through MCP config plus Mojang's mappings. Then every part was rewritten for Fabric and 26.3:

- **Forge replaced with Fabric:** registration, events, packets and config.
- **Item NBT moved to data components:** magazine data lives in `custom_data`.
- **GUI rewritten:** `GuiGraphicsExtractor` replaces `GuiGraphics`, and `Matrix3x2fStack` replaces the old pose stack.
- **Rendering rewritten** for submit collectors and particle render states.
- **Mixins aimed at Refabricated:** every mixin was checked against Refabricated's real classes, with target, method
  and descriptor, call targets, handler signatures and `@Shadow`s all checked.

## What's in it

| Part | What it does | Where |
|---|---|---|
| Magazines | Real magazine items (`taczoverhaul:magazine`) for every magazine-fed gun. Reloads come only from magazines you carry. A reload hands back the old magazine with the rounds it still held (reload escrow), so no ammo is lost or duplicated. Load and unload magazines in the inventory. A picker opens on holding Reload, and you scroll it to choose a magazine. Clip and shotgun feeds keep TaCZ's own reloads. | `mag/`, `MagControlClient`, `MagazineClient` |
| Magazine models | A magazine item shows the gun's own magazine, cut out of the gun's model, with its rounds. | `MagazineClient` (a Refabricated `DynamicItemRenderer`) |
| Weapon condition | Guns wear as they fire. Worn guns kick harder and jam. There is a condition bar on gun slots and a condition line in the tooltip. | `limb/`, `rev173`–`rev175` mixins, `ConditionBarRev177` |
| Ballistics | Rounds chip blocks, which stay damaged (persistent block damage), punch through soft materials, breach doors (shotguns) and leave cracks. Hit decals and impact sprites mark the impacts. | `vn/persistentballistics`, `BulletHoleVisualMixin`, `PelletDecals` |
| Casings | Spent casings fly out and lie on the ground for a while. | `GroundCasings` |
| Free aim | The gun moves inside the screen before the view turns. | `FreeAim*` |
| Handling | Smoother recoil, speeds for aiming and sprinting, revolver and bolt timing, game balance values. | `RecoilRev11`, `GameBalanceRev7`, `AdsMovementRev50` and others |
| Settings | Under Mod Menu → TaCZ Overhaul: Magazine system (takes effect after a restart), TaCZ crosshair, Stronger recoil, Persistent block damage, Bullet casings drop, Free aim. | `OverhaulSettingsScreen` |

## Pack decisions

- **Jams are the pack's** (Andy's gun jam picks, 2026-12-18; `limb/Jams`, `JamsClient`):
  - Every TaCZ gun can jam, not only the ones in Overhaul's catalog, except the pack's own old-world gunpack guns. Those keep their own wet misfires.
  - A wet gun jams twice as often: rain, standing water, soaked through, or under water or crawled through mud in the last two minutes.
  - There are three kinds: misfire, failure to eject and feed jam. Guns worked by hand and revolvers only misfire.
  - R clears a jam in that kind's time. Inspect no longer clears, so T only inspects.
  - NPCs that fire through the pack's code wear their guns and jam the same way.
  - Clearing is shown to everyone near (`Jams.ClearShown`). Their clients draw one shared clear move on any gun's model in
    first person (`limb/JamPose`, after TaCZ poses the model: `rev173/mixin/JamPoseMixin`), rack the off arm in third person
    (`JamArmsMixin`), and play the gun's own rack and magazine sounds, plus a case flipping out of a failure to eject.
- **The TaCZ crosshair stays on.** Overhaul hides it by default; the pack keeps it, as it had it before. It can be
  turned off in the settings.
- **The future's dead drop Overhaul magazines.** Jaymo's Powers (`GunGear.overhaulMagazine`) calls `MagData.loot` by
  reflection, so a magazine-fed future gun's magazine drop is an Overhaul magazine and the gun can be reloaded. Guns
  Overhaul doesn't take magazines for still drop Powers' own magazine.
- **No crafting:** TaCZ's benches are uncraftable in the pack, and future gear is loot only (Andy, 2026-11-17), so
  Overhaul adds no recipes.
- **Left to the pack's own systems:**
  - Limb health and medicine: Wounds.
  - Stamina and breath.
  - Ragdolls and corpses: Kitchen.
  - Your body in first person: First-person Model.
  - Dropped items: Interactic Renewed.
- **The HUD hider was dropped.** Overhaul hid the vanilla HUD while aiming, which would hide the pack's own HUD.
- **The settings screen was replaced.** Overhaul's own screen had a page per dropped system. The Mod Menu screen
  above holds only the switches for parts that were ported.

## Dropped (TaCZ: Refabricated 1.0.x lacks what they hook)

| Dropped | Why |
|---|---|
| Cancelling pending shots when a reload starts (`ReloadClientStartRev16`) | Refabricated's client player has no pending-shot queue. |
| Stop aiming while reloading or bolting | Refabricated has no `isForceAimExit*`. |
| Rangefinder speed readout | Refabricated has no rangefinder. |
| Third-person external shells | Refabricated has no external shell renderer. Ground casings still work. |
| Per-gun shell models | Refabricated keeps shell models per ammo only; casings use the ammo's shell. |
| Gun Durability compat | That mod isn't in the pack. |

## Not ported yet (phase 2)

**Optics.** Overhaul's scope rendering, depth of field, and thermal and night vision use Forge-era shaders and
render-to-texture. Their sources and shader assets are under `pending/optics`, and none of it is compiled or shipped.
Picture-in-picture scopes are not planned. TaCZ's own scopes work as before.

## Checked, and not checked

**Checked:**
- The port jar builds.
- Every class listed in the six mixin configs is in the jar.
- A static check matched every mixin target, method and descriptor, call target and handler signature against
  Refabricated 0.8.5-beta1's classes and the 26.3 sources.
- Every `@Shadow` resolves.

**Not checked:** no game or server has been run with it, per the repo rule. Mixins whose target moved will fail
quietly, since `defaultRequire` is 0, so the first real check is a playtest. In that playtest:
- Watch the log for `taczoverhaul` mixin warnings.
- Reload a future rifle from a dropped magazine.
- Check the condition bar.
