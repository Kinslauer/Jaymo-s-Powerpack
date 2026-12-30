# Moving land - a trial piece, for ops
- **Ground that moves with you on it**: step 2 of Longbone waking (the run along its back and the hand need it). There's nothing in the world
  yet, only a trial piece for ops: `/movingland rises`, `swells`, `turns`, `leans` or `still` puts one over your head with you on it (it
  starts after 3 seconds), and `/movingland clear` takes it away.
- You can walk, jump and sneak on it. A turning piece turns your view with it, but not with Reduced motion on.
- Mobs and dropped things ride it too. It doesn't push you with its sides yet.
- Where it is comes from the clock, so nothing is sent while it moves. With no piece about it costs next to nothing; with one, about 3
  microseconds a tick for each body on it (measured in a game test). Drawing hasn't been measured: some 800 blocks are drawn again each frame.
- Classes: `farshore/land/` (`LandPiece`, `LandMotion`, `LandShape`), `MovingLandMixin`, `MovingLandSneakMixin`, `MovingLandFloatMixin`, client
  `LandPieceRenderer`.
- Game tests ride pigs through every motion, jump, fall onto it from 55 blocks up, and walk into its wall. No player has stood on it yet.
