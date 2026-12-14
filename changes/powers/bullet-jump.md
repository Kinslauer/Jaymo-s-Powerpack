# bullet jump - spend the air jump to shoot off the ground
- **Bullet jump** (Andy: "players with a double jump should be able to consume the mid air jump to bullet jump off of
  the ground for a quicker but shorter distance ... high agility characters with no double jump should get this too"):
  jump, then press Jump again while still rising (the first 4 ticks off the ground, before any air jump takes a press),
  or press Jump in a slide. The body shoots off the way you look, up, level or slanting down (never into the ground):
  0.9 blocks a tick times Agility's factor (1.1x out of a slide), lift kept between 0.18 and 0.62, so it lands sooner
  and shorter than a jump and a double jump. Costs 3 feathers (`BulletJump`, `BulletJumpClient`).
- **It spends the air jump you would have had**, in this order: a power's (or the Draught of Mettle's), a Kingdoms
  Sorcerer's, a core power's step, the gravitite set's, a cloud in a bottle's. That one stays spent till you touch down;
  Wind keeps its other hops. With none of those, 40 Agility or more gives it for nothing (`BulletJump.source`).
  `PowerJump`, `CoreMotion` (server) and `PowerJumpClient`, `CoreMotionClient`, `ArtifactBaublesClient`,
  `AetherGearClient` (client) count it.
- **The look**: a dart tipped along the launch with a quarter turn about its length, arms swept back, legs trailing,
  knees tucking for the landing (`RunMovesPose`, move 17). The power's own air-jump burst goes off under the feet
  (`PowerJump.burst`), else a small puff of air; a sweep and a breeze hop sound.
- Built by PR checks only; not played. Not checked: how it feels next to the slide jump, the long jump and the air
  combo's enemy step in play.
