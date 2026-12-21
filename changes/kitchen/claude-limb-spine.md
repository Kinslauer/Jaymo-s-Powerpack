# torn-off heads pull out the spine (Limb by Limb)
- **The spine comes out with the head** (ported from sh4de0's Limb by Limb, LGPL-3.0-only; `client/gore/torn/Spine`,
  `SpineMesh`, `SpineTuning`, `Spines`): a chain of twelve vertebrae, wider toward the bottom, hangs from the skull's
  socket and swings under its own weight; it bends but never folds like a rope, and lies on what it falls on. The first
  carries shreds of the neck, some others lumps of flesh, and the last ends in torn meat and the cord. As the head flies
  off, the spine slides out of the hole in the neck after it vertebra by vertebra, each one cracking as it comes through;
  the body keeps its torn collar with the spine's hole. With blood on it drips from its torn end a while (a body that
  bleeds); with blood off it's the same shape in the chin's skin, darker (no bone, no red). A skeleton's is bare bone.
  Stone, slime, snow, wood and spirit bodies have none.
- **When**: a head torn off (never a blade's clean chop) pulls it out at `Dismember#SPINE_CHANCE` (0.2). In Vanilla+ every
  head comes off by a blade (`pw.core.Severing`), so it only happens through `Severing#tearHeadWithSpine`, kept for a
  later wave's executions (the head torn off with its spine, the attacker credited with the kill). `Gibs#severed` takes
  clean and spine now.
- **A bone from the spine**: right-click (or the interact key, "Pull out the spine") on a Vanilla+ head with its spine
  (`Gib#interact`) gives a bone, cracks, and the spine is gone for everyone; the head is then as it was before.
- **Drawn from the head as it's drawn**: the skull's socket is read from the pose the head's neck is drawn with
  (`TornDraw#emit` for Powers' heads, `GibRenderer` for Vanilla+'s), and the vertebrae go out in the same pass (the torn
  ends' sheet with blood on, the body's own texture with it off), so the spine never lags the head. Jaymo's Powers says
  which heads have one through `TornBridge#spine`. A head drawn by another pass than the world's (a shadow's) gets none.
- **Cost**: a spine is simulated only while its head is drawn (near and in view) and still moving, at most 8 at once (the
  oldest rest); a settled one rests until its head moves. Each vertebra's mesh is built once and cached, and a frame
  makes nothing new (its nodes and turns are kept in arrays). Its state is the client's, but whether the head has one
  (synced on the head).
- Licence: `LICENSE_limb_by_limb` lists the spine files; each names its Limb by Limb source and what changed.
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only. Not looked at in game:
  how it hangs and lies, the crack sounds, the drips, Sodium/Iris and shader shadows, low-end mode (no separate switch).
