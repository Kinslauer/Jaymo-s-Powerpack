# no learning rings at the right edge
- **Learning moves**: the ring with a move's silhouette no longer shows at the right edge of the screen while a move is being learnt or once it's learnt. Learning itself is unchanged: sightings, blocks and stops still count, and a learnt swing still plays its level-up sound. Context hints at the right edge now sit at the top of that zone.
- Removed `LearningHud` and `LearningFigure` (client only); `Learning` on the server is untouched.
- Built in PR checks only; not played.
