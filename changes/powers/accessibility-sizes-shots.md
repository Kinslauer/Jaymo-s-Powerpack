# accessibility 3 - blow warning size, shot warnings
- Andy's Game Accessibility Guidelines picks (2026-12-19), last of three.
- **Blow warning size** (Settings > Accessibility, and HUD and hints): Normal, Large (1.5 times) or Largest (twice). Grows the mark round the lock dot or the crosshair, the red lock dot in combat mode (3, 5 or 7 pixels across), and strengthens the edge glow for a blow from out of view by the same share (`CueSize`).
- **Shots at you**: whoever has drawn on you shows a steady white glow at your screen's edge from their side, with one small dot where a blow's chevron would be, from full draw until they shoot: a bow or trident fully drawn, a loaded crossbow, a gunner taking aim, a gun up at the eye. A mob counts when you're its target, a player when they look straight at you. Checked every 4 ticks for each player within 48 blocks, sent only when it changes (`ShotWarnings`, `IncomingBlowsClient.shots`, `FutureGuns.aiming`).
- Built; not played.
