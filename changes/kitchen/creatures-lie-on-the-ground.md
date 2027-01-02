# Knocked-down creatures lie on the ground, not in it
- A dragon, beast or other creature with a GeckoLib model that's knocked limp, gets up again or lies dead no longer sinks into the floor: wings, tails, claws and weapons
  lie along it, and a body whose model reaches lower than its ragdoll is set down on its lowest part. It follows stairs and slopes.
- What comes up off the ground turns there over a few ticks. Done less and less from 40 to 48 blocks away.
- Drawing only: how they fall, where they lie and what can be hit are as they were. `GeoGround`, `GeoSettle`, `GeoLimpMobMixin`.
- **Still falling**, what has already reached the ground is held up as fast as the body comes down, so feet and toes no longer dip in as it lands.
- **How long they lie** is as it was for the modded people: some of them could lie at rest for six seconds, where they never lay much over two. A modded body that rocks on the spot no longer begins its rest again and again.
