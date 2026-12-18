# The Void Armory's flintlocks on TaCZ
- With TaCZ in, the Void Armory's flintlocks are a TaCZ gun again: the **Void Flintlock**, our belt pistol drawn in the void's colours (purple-black stock, violet fittings, a purple flash in the pan), with its own shot sound (the pistol's report with a rush and a falling whine). Andy, 2026-12-18: "make all the medieval weapons into tacz".
- The power's rules are kept. They come out of the rift loaded, a pair. They're never reloaded: R does nothing. A spent one you drop is a loaded one in your hand. The shot is the power's own: a 9 through everything in line out to 48 blocks, more when corrupted, with the void's sparks.
- TaCZ fires only the main hand, so with one in each hand the loaded off-hand pistol comes over to fire next, a moment after the shot. The spent one goes to the off hand and loads itself there as before.
- In the Far stance the pistol charges while you hold it up at the eye, aiming down it (it used to charge while the click was held), and it's never spent.
- Without TaCZ, the old item is unchanged.
- Pose sheet: art/guns/tacz/void_flintlock-poses.png. Classes: power/arsenal/ArsenalFlintlock (TACZ, isTacz, spent, setSpent, taczFired, tick), ArsenalFar (aimedCharge), armory/DualFlintlocks, TaczFlintlocks, TaczGuns.aiming, OldGuns, FlintlockDraw, mixin/tacz/TaczBulletAmmoMixin; tools/gen_tacz_flintlocks.py.
- Built; not played.
