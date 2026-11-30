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
  heavy stone low and short, wood, soil and sand higher. They land as blocks where there's room, or drop as items. Each
  one is noted where it came from, as a vanilla blast's broken blocks are, so a settlement's builders put it back or the
  wild ground heals over it; one that lands back in its own hole is left alone.
- Classes: `BlastWave` (new), `sailing.ImpactFx` (each look's lift, throw and concussion), `sailing.Bombardment`
  (thrown blocks), `mixin.fifth.ExplosionRingMixin`, `client.inhabitants.Concussed`, `client.mixin.ConcussionSoundMixin`.
- Built; not played.
