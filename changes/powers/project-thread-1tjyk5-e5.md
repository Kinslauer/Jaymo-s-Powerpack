# Halcyon twice the size with real fins; Slow Falling only inside the Cloud Sea
- **Halcyon is 100 blocks long** (was 50). `HalcyonBody.SCALE` (2) grows her shape, and with it her deck, the saddle,
  where Malgrin roots, Malgrin's strike area, her deck collision search, the dock's set-back, her fight and free flying
  heights, and the rider's look-ahead for ground. Her voxels stay one block each (`HalcyonModel` builds the body in
  blocks and grows the fins, flukes, spikes and markings by the scale), about 13,000 quads.
- **Fins fixed**: both pectoral fins were turned under her belly and hung down like legs. They now swing out to her
  sides, a little below level, swept back, and lie flat (`HalcyonRenderer.FIN_OUT`, `FIN_SWEEP`).
- **Slow Falling only in the Cloud Sea** (Andy: "slowfalling should just activate for the cloud sea, it should not be
  active in the aether it self or in the overworld after you fall out of the cloud sea"): `WindAether.cloudFloat` tops
  up a 2 s Slow Falling while you fall through the Cloud Sea band and takes it off the moment you leave it, up or down.
  The 30 s Slow Falling on dropping into the Overworld's sky is gone, so free fall and dive poses work there again.
  A longer Slow Falling from a potion or a power is left alone. The fall from the Overworld's sky to the ground is now a
  real fall.
- Built; checked her shape in an offline render of the voxel meshes. Not played.
