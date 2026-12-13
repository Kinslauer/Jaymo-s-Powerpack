# Cubism (Coolpick)

"Cubism" 0.5.0 by Coolpick (Fabric, Minecraft 26.3), released under the MIT License (the full text is in `LICENSE` here).

Followed for home's real land seen from deep space (`HomeMap`, `HomeMapClient`, `HighSkyClient.land`): the way its planet
map reads a world, a coarse grid of ground heights, water depths and biomes sampled from the world's generator on
low-priority threads without making any chunk, kept in the world's folder; and its colours for that map (water by its
biome's colour, darker the deeper, with ice on frozen shallows; snow on cold biomes and high ground; bare ground for the
few biomes whose top isn't grass, from its table; grass elsewhere). The colour table is copied; the rest is rewritten for
our ball and its mapping. Cubism itself is not in the pack: it is a world type and would replace our stack of skies.
Thank you, Coolpick.
