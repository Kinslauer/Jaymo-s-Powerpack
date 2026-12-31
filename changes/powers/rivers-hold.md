# Rivers and mountain lakes keep their water
- **Rivers and lakes above the sea stay full.** They used to run dry over their first step within minutes of somebody
  coming near. They pour over their steps now, fill up again after a bucket, and half-dry stretches in worlds you already have
  fill back up as their water moves (a stretch that is bone dry stays dry). (Dynamic Waters port 13.1.1-26.3-jaymo.3: `RiverHold`.)
- **Dig into a bank and the water comes out**, up to 128 blocks of it, so ditches and moats still fill.
- **Lakes don't end in a straight wall of water any more.** Where a cave had opened the ground across a chunk border, the
  lake had no bank there. New land only: lakes already cut square stay as they are. (`CoarseHeightField.trueSurfaceAt`.)
- Game tests for both, run on every PR that changes the port. Built; not played.
