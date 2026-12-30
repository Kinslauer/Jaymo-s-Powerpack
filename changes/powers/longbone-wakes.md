# Longbone wakes - a dig on the Far Shore, and the hill behind it
- **The dig**: north along Longbone from Ribstead, four people from home (Wendle, Lathe, Tatter and Kerrec) are drilling into a world everyone
  takes for dead. Each has things to say before and after. Someone at Ribstead can tell you where they are.
- **It wakes**: tell Wendle to go on, or walk right up to the hill behind the camp. The ground gives, the drill stops, and the hill opens its
  eye. Once in a world, for everyone who's there. Afterwards it opens for whoever comes near, and Lathe can take you back through it.
- **It isn't an enemy**: hit the eye and it shuts for half a minute. That's all it does.
- **Sounds of Longbone**: breathing, wind, creaking ribs, and a ripple over the screen when the ground gives (not with Reduced motion or in
  low-end mode). From The End Update by Vis, with permission (`licenses/end-update/`).
- **Worlds that already have a Longbone** get the dig laid when nobody is within 64 blocks, if nobody has dug or built there.
  `/farshore dig wake`, `forget` and `lay` for ops.
- Classes: `farshore/wakes/` (`LongboneDig`, `LongboneEye`, `LongboneCrew`, `LongboneTalk`, `LongboneSounds`), `ShoreLand`, client
  `LongboneEyeRenderer`, `LongboneRipple`. Plan: `docs/Longbone-Wakes-Plan.md`.
- Built, with game tests for the land, the camp, the eye's timing and the words; not seen or heard in the game.
