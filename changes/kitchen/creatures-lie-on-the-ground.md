# Knocked-down creatures lie on the ground, not in it
- A dragon, beast or other creature with a GeckoLib model that's knocked limp, gets up again or lies dead no longer sinks into the floor: wings, tails, claws and weapons
  lie along it, and a body whose model reaches lower than its ragdoll is set down on its lowest part. It follows stairs and slopes.
- What comes up off the ground turns there over a few ticks. Done less and less from 40 to 48 blocks away.
- Drawing only: how they fall, where they lie and what can be hit are as they were. `GeoGround`, `GeoSettle`, `GeoLimpMobMixin`.
- **Still falling**, what has already reached the ground is held up as fast as the body comes down, so feet and toes no longer dip in as it lands.
- **How long they lie** is as it was for the modded people: some of them could lie at rest for six seconds, where they never lay much over two. A modded body that rocks on the spot no longer begins its rest again and again.
- **Just short of the ground**, a body that has come to rest is let down on it, by 6 pixels at most and eased. One that hovers of itself isn't.
- **Claws and wings deep in the floor** are lifted out sooner the deeper they are, and the body is let down again as soon.
- **Getting up**, a creature's limbs, head and tail gather way out of how they lay instead of snapping to the first pose of the rise.
- **Flat creatures** (a ray, a broad crab) lie on their belly or back as they came down, where they were stood up on their edge. Whatever gets up comes up over the side it's drawn on.
- **Flat creatures with legs** (sunback, shardback, brood queen) come down on their belly with the legs out to the sides, and push themselves up again, where they lay on straight legs as they stand.
- **A limb turned up off the ground** is turned less when that puts it into another part; the body is lifted a little instead.
- **A limp leg** no longer turns right over from one moment to the next.
- **Creatures that hover low** (the void ray) keep their wing tips out of the ground as they flap. Only near the ground and within 24 blocks.
