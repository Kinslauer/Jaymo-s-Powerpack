# Nanites with friends

- **Share energy.** Crouch and press the suit key with empty hands, looking at a friend with nanites in them within 8 blocks: a stream of
  your cubes flows across, 10 energy a second out of your bar and 8 into theirs. Press it again to stop. It also stops when you're too far
  apart or out of sight, when they're full, or when you're down to your last 10. You both get a line telling you, and the controls hint shows it.
- **Fly together.** On thrusters or as the swarm, within 6 blocks of a friend who's flying too (thrusters, swarm, glider or elytra), the
  flying costs a quarter less energy.
- **Room in the boat.** While you're the boat, a friend can right-click you to sit in the back. You steer, they can use what they hold. A
  pet of yours that isn't sitting climbs in by itself once you've floated beside it a moment, and gives a friend the seat. It jumps out at a
  foe close by. Dive and they pop up at the surface; run aground and they're set down on the nearest ground.
- Technical: new `ShareRules`, `ShareServer`, `ShareStream`, `BoatRide` and its two mixins; `Belongings` is now in the list of classes that
  hold saved data. Ported from Nanotech Body (MIT); pets and companions climbing in is ours. Three game tests cover all of it. The stream of
  cubes and someone sitting in the boat were not seen in a game.
