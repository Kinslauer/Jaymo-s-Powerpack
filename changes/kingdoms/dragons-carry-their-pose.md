# Dragons pass from one move into the next without springing
- **Between moves**: a dragon's pose is carried from one animation into the next over six ticks, instead of by way of its
  built pose. Landing, a wing sweep, a tail sweep, a stretch and setting off at a walk no longer snap a wing or a claw round in one tick.
- **Taking off**: the skin of a folded wing, which is drawn narrower, spreads with the wing. Zephyrus's was at its full width at once.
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
- **Folded wings**: one rule for every dragon. A wing stops at the middle of the body, so the two no longer pass through each
  other, and is held off the ground, the body, the legs and the tail by its shoulder and the joint after it, so it keeps its shape.
- **Landing**: wings, tail and head stay over the ground as a dragon comes down to it, and its feet come down to where they'll stand.
  Raevyx, Ignivorus and Zephyrus no longer hop back into the air as they touch down: their "landed" animations begin in the
  air, and are played from where the body is down (`TouchDown`). The animation files are as Saint made them.
- **Never back in time**: asked how it looks a hair earlier than it was last drawn, a dragon is drawn as it last was. Before, every clip
  it had just begun stopped, and it stood in its built pose while it walked (`PoseCarry.onward`).
- **Landing, drawn twice in one moment**: Raevyx's and Ignivorus's landing is skipped ahead once, not once for every time it's drawn, so
  it no longer runs off its end and throws the whole body round (`TouchDown`).
- **Spinning and turning**: feet in the air go round with a body that whirls, even when it's drawn twice in one moment. A dragon turning on the spot
  sets its feet down round its middle and only a little ahead, so it doesn't stand with its hind legs crossed when it stops short.
- **Short legs** that run are carried over evenly instead of lagging and whipping through (young dragons), and take longer, calmer steps.
- **The Wyvern** walks by swinging its legs and wrists in its own animation again, exactly as it used to once it's under way: its short legs
  snapped at the knee when they stepped. As it stands and turns, its feet and wrists are still set on the ground they're on (`PartDragonFeet`, `WyvernModel`, `GrownWings`).
- **The Wyvern setting off and stopping**: its feet are let go, or taken, one after the other and picked up for it, and the leg on its way forward bends at the knee.
  Both used to be dragged along under the body.
- **Taking off**: a dragon's feet let go of the ground once the legs no longer reach it. They kept reaching for it until it was five blocks up, and then
  the legs were flung round into the flying pose at once. The same as it comes down.
- **Once down, feet stay down**: as a dragon goes from its landing, or any other move, into standing, the feet on the ground stay on their spots
  instead of being dragged to where it stands, and Ignivorus's knee straightens by degrees.
- **Turning** starts and stops gently instead of in steps of the body, so a turning dragon's legs are swung round less at once (`TurnEase`).
- **Ignivorus's heels** are stood up when its foot would be pressed through the ground.
- **Cheaper**: laying a dragon on the ground takes about a quarter less time and hardly any memory (under 1.2 KB a frame, from 25 to 39).
- Walking animations are worked out once a frame, on the walk's own clock; carrying the pose over allocates nothing.
- Drawing only: hitboxes, when and where a blow lands, flight and speed are as they were. Further than 96 blocks off a dragon is drawn as before.
- Classes: `PoseCarry`, `TouchDown`, `TurnEase` (new), `Gait`, `Grounding`, `DragonFeet`, `PartDragonFeet`, `WyvernModel`, `WingFan`, `WingBoards`; hooks in `SaintsDragonRenderer`,
  `AetherDragonRenderer`, `AetherionDragonRenderer`, `FireDragonRenderer`, `WindDragonRenderer`.
- Measured by replaying filmed cases on the real models and animations outside the game, and filmed in it. Not played by people.
