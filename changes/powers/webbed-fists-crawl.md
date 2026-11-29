# webbed fists you can see, wall crawl that lasts with them, ceilings
- **Webbed fists** show on both hands: matted web winds on from wrist to knuckles, creeps and breathes while it's on,
  swells with a punch and shrivels off when it dries (`WebFistsClient`, textures from `tools/gen_web_fists.mjs`). On the
  arm through every pose in third person, and on your own hand in first person.
- **Wall crawl** lasts as long as webbed fists are up. When they fade on a wall, the regular hold for your mastery starts
  from there, then you slip as before (`WebParkour`, `WebParkourClient`).
- **Ceilings**: every web slinger can crawl upside down, fists or not. In the air under a ceiling hold Sneak (look up if
  there's a wall ahead too), or climb a wall up to it; the movement keys crawl, letting go of Sneak or Jump drops you. It
  lasts while webbed fists are up, else for the regular hold, which comes back when you land. Everyone sees you on all
  fours under it (`WebParkourPose`).
- Built; not played.
