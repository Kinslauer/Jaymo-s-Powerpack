# Dragons pass from one move into the next without springing
- **Between moves**: a dragon's pose is carried from one animation into the next over six ticks, instead of by way of its
  built pose. Landing, a wing sweep, a tail sweep, a stretch and setting off at a walk no longer snap a wing or a claw round in one tick.
- **Walking**: the legs step in time with the walk animation and the body's bob, with the order, length and timing of its
  own steps, and a planted foot stays where it is. Toes of a walking foot lie flat.
- **Ignivorus's wings** fold finger by finger on their own joints, so a finger bone no longer flips over half way. They open
  over seven ticks for a wing sweep (it was four).
- **Aether Dragon's tail sweep**: it hops round with the spin and lands on its feet, instead of its feet skidding round under it.
  Its head is lifted clear of the ground by degrees.
- **Running, stairs and carrying a rider**: the last foot down waits for another before it's lifted, legs that swung together take
  turns, and steps lengthen before they hurry. A foot is set by its sole, so fewer hang over the edge of a block.
- **Setting off and short legs**: feet no longer swing out all at once as a dragon sets off, and a young Notus bounds in longer
  strides instead of flickering its legs. Very fast, a dragon goes by its own steps again; Zephyrus always does.
- **Tails** bow up off the ground along their whole length, and a broad fin at the tip is measured as it's really drawn. Aetherion
  carries its feet lower, so its thighs go less far into its belly.
- **Cheaper**: laying a dragon on the ground takes about a quarter less time and hardly any memory (under 1.2 KB a frame, from 25 to 39).
- Walking animations are worked out once a frame, on the walk's own clock; carrying the pose over allocates nothing.
- Drawing only: hitboxes, when and where a blow lands, flight and speed are as they were. Further than 96 blocks off a dragon is drawn as before.
- Classes: `PoseCarry` (new), `Gait`, `Grounding`, `DragonFeet`, `PartDragonFeet`, `WingFan`, `WingBoards`; hooks in `SaintsDragonRenderer`,
  `AetherDragonRenderer`, `AetherionDragonRenderer`, `FireDragonRenderer`.
- Measured by replaying filmed cases on the real models and animations outside the game. Not built and not played.
