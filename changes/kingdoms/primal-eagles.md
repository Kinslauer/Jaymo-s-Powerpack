# Primal's harpy and Philippine eagles, their nests and eggs
- Andy (2026-12-23): of Primal's eagles, "Bring in just those two" (`docs/Primal-Plan.md`, patch 2). Models, coats, chick,
  nest, eggs and calls are Primal's (MIT, `licenses/primal/`). How they fly, hunt and nest is our own code, after Primal's,
  written so that the two eagles we already have can take it next.
- **Harpy Eagle** (jungle, sparse jungle) and **Philippine Eagle** (bamboo jungle). They don't spawn loose: they come with a
  nest, on the highest treetop or ground of its chunk, 20 blocks or more over the sea, tried in one chunk of every 8 by 8.
  One to three birds; a third of the nests have one or two eggs. Only in land made after this update.
- **Flight**: they beat their wings to climb, glide on the level and stoop with folded wings at three times their pace. The
  blow grows with the speed.
- **Snatch and drop**: hungry, by day, they take chickens, rabbits, parrots and small wild things they can see from the air.
  They lift what is under 0.8 of their own size 20 blocks up and drop it, or carry it to the nest if chicks wait there, who
  grow by two minutes from the meal. What has been dropped once and lived is struck the next time. A roof, a tamed dog
  within 16 blocks or a scarecrow keeps them off.
- **People** are attacked only within 7 blocks of the nest (half that sneaking; screeched at from 14), over an egg, or when
  they hit one. A player shrunk small enough is lifted too; sneaking gets out of the talons, and 2 health of harm to the bird
  makes it let go.
- **Nests and eggs**: an empty hand takes an egg and an egg in hand goes into a nest. Its birds hold a theft, or a broken
  nest, against the thief for a minute. Eggs hatch in the nest or on the ground, where they can be trodden on. A bird whose
  nest is gone takes another within 64 blocks or, after a day without, builds one (mob griefing on). A fed pair lays now and
  then. Shears or silk touch take the nest whole; otherwise it gives sticks.
- **Lookout**: one that sees a monster within 24 blocks screeches and wheels over it for five seconds, at most every 15.
- **At rest** they fold up, preen and look about, and they keep to the perch at night and in rain.
- No taming yet: that comes with patch 3.
- Cost: each bird thinks twice a second (one look for monsters within 24 blocks at most, one for prey within 32 a quarter of
  the time) and about its nest every ten seconds. Paths through trees are looked for at most every two seconds, only when the
  straight way is blocked. Nests are plain block models with no block entity. Nothing runs per frame but the birds' own poses.
- Built, with five game tests (the snatch and drop, coming home, the theft, hatching, what a nest gives); not played.
