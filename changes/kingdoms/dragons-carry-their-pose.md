# Dragons pass from one move into the next without springing
- **Between moves**: a dragon's pose is carried from one animation into the next over six ticks, instead of by way of its
  built pose. Landing, a wing sweep, a tail sweep, a stretch and setting off at a walk no longer snap a wing or a claw round in one tick.
- **Walking**: the legs step in time with the walk animation and the body's bob, with the order, length and timing of its
  own steps, and a planted foot stays where it is. Toes of a walking foot lie flat.
- **Ignivorus's wings** fold finger by finger on their own joints, so a finger bone no longer flips over half way. They open
  over seven ticks for a wing sweep (it was four).
- **Aether Dragon's tail sweep**: its legs go round with its body instead of twisting on the spot, so its feet skid round. Its head is lifted clear
  of the ground by degrees.
- Drawing only: hitboxes, when and where a blow lands, flight and speed are as they were. Further than 96 blocks off a dragon is drawn as before.
- Classes: `PoseCarry` (new), `Gait`, `Grounding`, `DragonFeet`, `PartDragonFeet`, `WingFan`; hooks in `SaintsDragonRenderer`,
  `AetherDragonRenderer`, `AetherionDragonRenderer`, `FireDragonRenderer`.
- Measured by replaying filmed cases on the real models and animations outside the game. Not built and not played.
