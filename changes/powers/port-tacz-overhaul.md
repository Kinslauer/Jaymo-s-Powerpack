# TaCZ Overhaul ported to 26.3

- **TaCZ Overhaul** by M1k3hh (2.1, All Rights Reserved, shipped with the author's permission) is now in the pack. It is ported to Fabric 26.3 on TaCZ: Refabricated (`ports/tacz-overhaul`, built by the pack tasks).
- **Magazines:** magazine-fed guns now reload from real magazine items you carry.
  - The old magazine comes back with its leftover rounds.
  - Hold Reload and scroll to pick which magazine to load.
  - Load and unload magazines in the inventory.
- **Wear and jams:** guns wear as they fire. Worn guns kick harder and can jam; inspect a jammed gun to clear it. Gun slots show a condition bar, and the tooltip has a condition line.
- **Ballistics:** rounds chip blocks, and the damage stays. Rounds go through soft materials, shotguns breach doors, and impacts leave marks.
- **Other features:** spent casings land on the ground, free aim moves the gun inside the screen before the view turns, and recoil is smoother.
- **Settings:** in Mod Menu → TaCZ Overhaul. The TaCZ crosshair stays on.
- **Future's dead:** they now drop an Overhaul magazine for magazine-fed guns, so the guns can be reloaded (`GunGear.overhaulMagazine`, which calls Overhaul's `MagData.loot` by reflection). Guns without Overhaul magazines still drop Powers' own magazine.
- **Not ported:**
  - Overhaul's parts that overlap Wounds, stamina, Kitchen corpses, First-person Model and Interactic.
  - Its HUD hider.
  - Five hooks Refabricated lacks.
  - Optics, which wait in `ports/tacz-overhaul/pending/optics`.

  `PORT.md` lists each of these.
- **Testing:** the port and the pack both build, `checkPackMods` passes, and every mixin target and handler signature was checked against Refabricated's classes. **Not played:** no game or server was run.
