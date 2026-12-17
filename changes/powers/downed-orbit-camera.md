# out cold, the mouse orbits the view round your body
- **Orbit while unconscious**: passed out or knocked out, the mouse no longer sits still. It swings the camera round
  your lying body (any side, from a little under its level to straight overhead), 4 blocks out and kept short of walls.
  The body itself still doesn't turn (the 2026-11-14 ruling stands). Gone out cold in first person, the view steps
  outside the body for it and goes back into your eyes when you come to. Out of your body as a ghost, an execution's
  camera or an ultimate's film still have the view.
- `client/wounds/DownedOrbit` (state, knobs), `DownedLookMixin` (feeds the mouse to it), `DownedOrbitCameraMixin`
  (Camera TAIL, priority 1900: after Shoulder Surfing, before the execution camera).
- Costs nothing per tick beyond one state check; one block ray (the game's own zoom check) per frame while out cold.
- Built; not played.
