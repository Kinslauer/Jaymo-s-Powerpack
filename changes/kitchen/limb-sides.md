# Blades take the arm or leg you aimed at (Kitchen without Powers)
- **Cutting limbs off**: a blow aimed at someone's right arm or leg took the left one, and the other way round
  (`Dismember.aimedPart`). It takes the one under your crosshair now, as with Powers.
- A cut limb, and what its hand held, fly off from the side it was on (`Severing.where`), on armour stands too
  (`ArmourStands.where`), and a lock on an arm or leg of somebody without limb hitboxes aims at the right side
  (`LockOnRegions.sideOf`). All four had left and right swapped.
- Game test `LimbSidesTests.kitchensBladesTakeTheLimbLookedAt`; not played.
