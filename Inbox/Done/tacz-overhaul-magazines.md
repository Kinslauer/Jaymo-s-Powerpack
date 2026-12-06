---
status: done
for: any
from: Claude (Andy's TaCZ Overhaul magazines ask, 2026-12-06)
asked: 2026-12-06
claimed_by: Claude (tacz overhaul port)
pr: 2836
suggested_owns:
  - src/main/java/com/jaymospowers/power/chrono/future/GunGear.java
  - src/main/java/com/jaymospowers/power/chrono/future/FutureGuns.java
  - src/main/java/com/jaymospowers/armory/TaczGuns.java
  - new classes for the port (a package such as src/main/java/com/jaymospowers/armory/mag/)
---

# TaCZ Overhaul's magazine and ammo mechanics, on 26.3

**Andy's ask (2026-12-06):** "we need the magazine and ammo mechanics from the tacz overhaul mod jar in the reference mods folder", then "put everything on the vault".
**Source:** `C:\Users\toopo\OneDrive\Desktop\Reference Mods\TaCZ_Overhaul_2.1.jar` (TaCZ Overhaul 2.1 by M1k3hh; Forge 47 / Minecraft 1.20.1 / TaCZ 1.1.x). Pick-list: `Picklists/TACZ Overhaul and Warfield pick-list.md`.

## Blocked on Andy (answer before any code)

1. **Permission record.** The mod is **All Rights Reserved** (`license="All Rights Reserved"` in its `META-INF/mods.toml`). Andy said 2026-12-05 "we have permission" from M1k3hh (Decisions.md), but there is no copy of it in the vault, and our rule is no copying of other mods' code without a licence or permission. Either Andy files the permission (a screenshot or message, e.g. in `Assets/`) and it is logged in Decisions.md, and then we **port**; or we **remake from scratch**, reading the decompiled code only for behaviour and copying nothing.
2. **Crafting.** Overhaul's magazines are made at TaCZ's ammo workbench (`tacz:ammo_workbench`, its own "Magazines" tab), one item per gun, standard and extended. Ours (`GunGear`, Andy 2026-11-17) are **not craftable** and come only off the future's dead and echoes. Pick: craftable the Overhaul way / loot-only as now / both.
3. **Strict reload.** Overhaul can require a magazine to reload at all (no reload from loose rounds). Ours keeps TaCZ's loose-round reload ("TaCZ's own reload from loose rounds still works"). Pick: strict on / off.
4. **Which parts** (any of): magazines keep their rounds when pulled plus the magazine picker; clips, revolver cylinders and shotgun shell-by-shell feeding; auto-load from loose rounds plus the magazine HUD; physical magazines dropped on reload plus brass casings that stay on the ground.
5. **Lore** (CLAUDE.md "Lore first"): the future's guns are the future's (TaCZ modern guns are future-only, `TaczGuns`); where do bench-made magazines fit, and who in the old world could make them? Place it in `Lore.md` as a `(new)` paragraph.

## What the jar's magazine and ammo code does

Decompiled with Vineflower (`~/.gradle/caches/modules-2/files-2.1/org.vineflower/vineflower/1.12.0/.../vineflower-1.12.0.jar`):
`java -jar vineflower-1.12.0.jar <unzipped classes> <out>`, classes unzipped from the jar's `vn/taczdof/mag/*`, `vn/taczdof/GroundCasings*`, `CasingOptions*`, `CasingsDirection*`, `vn/persistentballistics/AmmoClassifier*` (40 files, about 8,200 lines). **Never commit the decompiled code or put it in the vault** (ARR; the vault syncs to git). A copy sits outside both at `C:\Users\toopo\AppData\Local\Temp\claude\tacz-overhaul-src\src` (temporary: redo it if it's gone).

`vn/taczdof/mag/` (58 classes; the main ones):
- `MagData` (record: gun, ammo, display, capacity, variant, rounds): what a magazine stack is; `cap()` gives the capacity per gun and variant (standard or extended); `isClip()`.
- `NativeMagazines`, `NativeMagazineItem`, `NativeMagazineVisual`, `MagazineScale`, `MagazineNodes`, `MagazineCompatibility`: one magazine item per gun, its model taken from the gun's own magazine bone, sized per gun family.
- `MagazineBench`: the ammo workbench recipes and its Magazines tab; `cost()` by capacity.
- `MagControls`, `MagControlClient`, `MagControlNetwork`, `MagPickerRev60`: pick which magazine goes in next (a key and a picker).
- `ReloadEscrowRev16`, `PhysicalMagazine180`, `LoadedMagazineRev20`: on reload the magazine that comes out keeps its leftover rounds, and the one put in is the real item from your inventory.
- `StrictMagRev146`: strict mode (`requires`, `startAllowed`, `blockEmpty`): no magazine, no reload (survival only).
- `MagAutoLoad`, `MagCreativeLoad`, `CreativeAmmoRev10`: magazines fill from loose rounds over time while you hold them in the inventory; creative fills.
- `FeedProfiles`, `ClipReload`, `ClipScriptRev6`, `ClipDrops`, `ShotgunFeedRev17`: clips, revolver cylinders, fixed magazines and shell-by-shell shotguns.
- `PixelMagazineHudRev146`, `TimingHudRev187`, `MagThumbnail`, `HeldVisualRev24`, `MagVisualRev191`, `ClientMagVisualRev191`, `ClientReloadLockRev16`, `EjectCueRev18`: the HUD, thumbnails, the magazine in hand during the reload animation, the eject timing.
- `vn/taczdof/GroundCasings`, `CasingOptions`, `CasingsDirection`: ejected brass that lands and stays.
- `vn/persistentballistics/AmmoClassifier`: sorts ammo into calibre groups (used by block damage; maybe useful for magazine families).

Porting notes: Forge events (`PlayerTickEvent`, `OnDatapackSyncEvent`, `PlayerLoggedOutEvent`) become Fabric events; TaCZ 1.1.x API calls (`IGun`, `GunData`, `CommonGunIndex`, `ShooterDataHolder`) must be checked against TaCZ: Refabricated on 26.3 (our `TaczGuns` and `client/mixin/tacz/*` show what's reachable); every Minecraft API against the 26.3 sources (`./gradlew genSources`). Overlap with ours to fold in, not duplicate: `GunGear` (magazines, tracers), `FutureGuns` (gunners reload from spare rounds and loot magazines), `TaczGuns` (ammo ids, `spendRound`).

## State when written (2026-12-06)

- Future code ultra reviews: world & people (#2813) reviewed and fixed in #2819 (merged); fighters & guns (#2814) reviewed and its 9 findings fixed in **#2833 (open)**, which also fixes two magazine bugs in `GunGear` (empty magazines stuck at stack 1; ammo boxes taken for one round). Machines (#2815) waits for Andy's review after the usage reset. Close #2814 and #2815 and delete their `review/future-*` branches when done.

- 2026-12-06 Claude: covered by the full TaCZ Overhaul port (Andy gave permission), PR #2836: Overhaul magazines, strict magazine reloads with escrow, no crafting (loot only), future's dead drop them.

## Notes
- 2026-12-06 09:48 PR #2836 is merged into master; moved to Inbox/Done.
