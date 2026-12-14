# interact outline over a downed body - fits the body lying down
- **Downed mobs** keep their standing hitbox, so Kitchen's interact outline stood a body's height above one lying in the grass. Powers now tells Kitchen how each downed body lies as it's drawn: long along the way it faces on its front or back, across it curled or on its side, and as high as it's thick; one sat slumped, sprawled or squashed keeps its footprint and sinks. The box rises with a body getting up onto a knee.
- Classes: `client/wounds/LyingBox` (new), `client/wounds/DownedPose` (`extract` records the pose), `client/wounds/DownedBodies.sink`.
- Built by CI only; not played.
