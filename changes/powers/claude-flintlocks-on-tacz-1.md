# flintlocks on TaCZ 1 - the musket and the blunderbuss, remade
- **Our musket and blunderbuss are TaCZ guns again**, remade from scratch (`tools/gen_tacz_flintlocks.py`, gunpack
  `assets/jaymospowers/custom/jaymos_flintlocks`, handed to TaCZ in `armory/TaczGuns`; TaCZ re-copies it into
  `.minecraft/tacz` whenever it changes, and the launch-time delete of that copy is gone). Our own models (walnut,
  blue-grey gunmetal, brass; a brass bell-mouthed blunderbuss), texture, sounds and animations: nothing of TaCZ's
  default pack is copied or changed.
- **Fire**: the cock falls onto the frizzen, the flint strikes, sparks shower into the pan, the frizzen is thrown open,
  the priming flashes and smokes, then the kick and the muzzle flash. Empty, the gun stays as it fired (cock down, pan
  open). GunBlast's fire and smoke still pour from the muzzle (`armory/TaczFlintlocks` hooks TaCZ's GunFireEvent;
  the future's modern muzzle flash leaves ours alone).
- **Reload** (3.15 s musket, 2.95 s blunderbuss), each step with its sound: half-cock, bite the cartridge, prime the pan,
  shut the frizzen, stand the gun on end, pour powder and ball, draw the ramrod, turn it, ram twice, return it, back to
  the hip and full cock. Inspect turns the lock up to you and tries the cock.
- **Held right**: the hands are solved onto the gun (right fist round the wrist of the stock, left under the forestock,
  and onto the cock, pan, muzzle and rod through the reload), the camera nodes sit on our own sight line; TaCZ's default
  state machine, rifle movement and third-person rifle pose.
- Damage as WeaponMod's: musket ball 20, blunderbuss 10 pellets of 4. Musket balls and shot are TaCZ ammo of ours.
- **WeaponMod's musket, blunderbuss and shot are replaced**: out of the creative tabs and JEI, their recipes make ours,
  and any still about (inventories, ender chests, open containers, held by mobs, on the ground) turn into ours, a loaded
  gun staying loaded. A WeaponMod bullet crafts into a musket ball and back (the flintlock pistol still fires bullets).
  Ours are in the Combat tab and JEI; TaCZ's own items stay hidden. Bayonet muskets are unchanged for now.
- GunBlast, OldGuns (no loading bar, Q swaps to a loaded gun), body-weapon and pack-weight rules treat ours as the old
  musket and blunderbuss.
- Pose sheets: `art/guns/tacz/musket-poses.png`, `blunderbuss-poses.png` (drawn by `tools/tacz_preview.py`, which
  follows TaCZ's own transforms).
- Built; not played in game.
