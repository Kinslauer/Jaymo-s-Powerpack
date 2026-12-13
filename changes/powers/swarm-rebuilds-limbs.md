# nanite swarm mends lost limbs, the cubes building them back
- **Swarm mends the body**: a nanite body that's lost an arm, a leg or its head gets it back by going into the scout swarm (half a second out is enough; hanging limbs are put back too). It used to only grow back slowly, a limb every 30 seconds, while downed.
- **The cubes build it back**: going back to the body, the cubes that were out come back together as before, then the mended limb's cubes build it out from the stump one after another (about a second and a half), and its dark insides light up once they're in. No happy-villager sparkles or chorus sound for this regrowth: the cubes show it.
- **Lost limbs aren't in the cubes any more**: a body missing a limb used to come apart (swarm, ball, hits) with cubes for the limb it hadn't got; now the cubes leave it out, as the body is drawn. Streamer safe still shows everything whole.
- A fitted prosthetic pops off as an item when the swarm mends that limb (same as any regrowth).
- Classes: `power/nanite/form/SwarmMend` (new), `NanoServer` (swarm timer), `client/power/nanite/cloud/CubeCloud` (lost limbs hidden in the walk, `backTogether`, `rebuild`, cores waiting), `PlayerFrame`.
- Not checked: a cut head to toe or shoulder to hip (half a body) isn't hidden in the cubes yet, only whole limbs; the voxel draw (`VoxelSubmit`) still ignores lost limbs.
- Built by the PR checks; not played.
