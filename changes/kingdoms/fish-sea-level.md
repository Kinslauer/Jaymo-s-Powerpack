# fish spawn in a One Dimension world's seas and rivers
- **Why the water looked empty**: cod, salmon, tropical fish, squid, dolphins, rays, our own sea fish and most other
  mods' fish may only spawn within so many blocks under the level's sea level. A One Dimension world (Andy's) answers
  with its top band's sea level, hundreds of blocks up in the sky, so no water in the Overworld was ever at the right
  height. The water caps raised before (40 fish at the coast, 48 at sea) had nothing to fill them.
- While a band's mobs are spawned the level now gives that band's own sea level (`SpawnSeaLevelMixin`,
  `Stacked.spawningSeaLevel`; the Overworld's is `Stacked.seaLevel`, with the higher sea). So the caps, schools and slower
  refill set before now do what they were set to. Everything else spawned by height is put right too: drowned only
  come up in water 6 or more deep, turtles on beaches, glow squid in deep caves, bogres above the waterline.
- An ordinary world, and Vanilla+, are unchanged. Not played.
