# Blast effects 3: the shockwave lifts bodies, big blasts concuss, shells throw blocks
- **Shockwave**: every body near a blast, standing or downed, is lifted and thrown out from it, the nearer the harder and
  less behind cover. Shells and mortar shells throw hardest, then heavy, round, stone and fire shot; chain and grape
  don't. Vanilla explosions (TNT, creepers, beds, crystals; not wind charges or ghast fireballs) add the lift to their own
  knockback. It stays inside the ragdoll caps (at most 0.45 blocks a tick added along the ground and up, never more than
  0.6 a tick upward), so nobody is sent across the field. Nothing on water hits or blasts under water.
- **Concussion**: a player right beside a big blast (a shell, a mortar shell, TNT or bigger) is concussed for 2 to 5
  seconds: slower steps, the eyes lagging, the view swaying slowly (Powers' screen daze, when Powers is there). Their ears
  ring for at least as long, and that ringing is the only one: the concussion's own buzz and muffle stay quiet while
  you're deafened. (The Impaler's concussion sways the view now too.)
- **Thrown blocks**: a shell's crater (cannon, ship or mortar shell) throws about 6 real blocks out on arcs as it's dug:
  heavy stone low and short, wood, soil and sand higher. They land as blocks where there's room, or drop as items.
  Nothing mends the hole (mending is only for the great ultimates, like gravity's meteor).
- **Wild craters no longer heal**: a blast away from any settlement (TNT, a creeper) leaves its crater as it is; the dirt,
  grass and sprouts no longer grow back over it. Craters already healing finish. Settlement builders still put back
  what a blast broke on their land, out of the storehouse, as before.
- **Warded ground mends itself**: inside a court wizard's warded plot or an Obsidian-born's Rune of Warding, a crater
  repairs itself: what a cannon, mangonel, mortar or TNT blast broke is taken without dropping anything, and after half a
  minute it comes back as it was, from the bottom of the hole up, about 8 blocks a second, each with a blue shimmer. A
  spot someone filled meanwhile stays theirs. Saved across restarts. A creeper in a court wizard's ward keeps that ward's
  own quick rewind, and a Rune of Warding still rewinds TNT at once. A shell throws no blocks inside a ward.
- **One ringing**: with Jaymo's Powers, a blast right beside you used to play Powers' ear ring and the deafness whine
  together. Now one wins: for half of all players (fixed for each) Powers' ring plays on and the whine sounds only for its
  first 1.5 seconds; for the other half the whine plays on and the ring is cut off after 1.5 seconds. Powers' ring is no
  longer muffled by the deafness it belongs to.
- Classes: `BlastWave` (new), `sailing.ImpactFx` (each look's lift, throw and concussion), `sailing.Bombardment`
  (thrown blocks), `mixin.fifth.ExplosionRingMixin`, `client.inhabitants.Concussed`, `client.mixin.ConcussionSoundMixin`, `client.FifthClient`, `BlastMend`, `Craters`, `WardMend` (new), `HeritageKits.obsidianWarded`, `mixin.equestrian.ServerExplosionMixin`.
- Built; not played.
