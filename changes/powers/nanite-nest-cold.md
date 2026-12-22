# The nanite nest: Shardlings, Sentries and Lurkers at the crater, and cold that freezes nanites
- **The nest**: where wild nanites fall (one falling star in six), a glowing heart settles on the star and a dark spire ringed
  with Lattice grows over it, a block every 3 seconds. Bloom Moss creeps out over natural ground from there, a few blocks at
  a time, out to 28 blocks, with Cube Blooms coming up on it. Never over anything built or farmland, and no biome. It only
  grows with a player within 96 blocks.
- **Its creatures** come up out of the moss, never within 12 blocks of you, and wander no more than 12 blocks past it: up to 4
  Lurkers at any hour (shut, they look like a block of moss), and at night up to 3 Shardlings (floating crystals that shoot
  shards, then rush you bare) and 2 Sentries (watching eyes with a beam of light: caught in it you glow, and every Shardling
  near comes). Lightning makes a Storm Sentry. None come up on Peaceful, and none anywhere else in the world.
- **Killing it**: nothing mines the heart. Freeze it: powder snow against two of its four sides, or ice or snow on all four,
  for 8 seconds. It frosts over as you watch, and its creatures come for you at the first touch of cold. Then it breaks
  (6 to 12 Seed Nanites, 2 to 4 Glow Nanites, 4 to 8 amethyst shards, and the star is still under it), the cold freezes its
  creatures, the spire falls in and the moss turns back into ground. Take the cold away too soon and it thaws.
- **Cold on any nanites** (nanite mobs, swarms, the nest's creatures): snowballs, ice and frost hits freeze them stiff for 2.5
  seconds, then 1.5, then 1 if you keep at it, back to the full time after 10 seconds without; powder snow holds them as
  long as they're in it. Nanites in a player aren't touched.
- **New blocks**: Bloom Moss (Silk Touch, or dirt), Lattice and Cube Bloom, to take home; three spawn eggs.
- Cost: nothing on the server while there's no nest; with one, a look at its four sides once a second, up to 6 columns every
  3 seconds and one entity search every 20 seconds, only on loaded land; a dying nest 32 columns every 4 ticks till it's
  gone. Client: a Sentry's light is 45 quads and 14 motes, 11 quads and no motes in low-end mode.
- To try it: the `nest` debug command beside `hive`.
- Classes: power/nanite/nest (NaniteNest, NestBlocks, NestHeartBlock, NestMobs, Shardling, Shard, Sentry, Lurker),
  power/nanite/wild/NaniteCold, client power/nanite/nest. From Nanotech Body (MIT), see licenses/nanotech-body.
- Built and game-tested; not played.
