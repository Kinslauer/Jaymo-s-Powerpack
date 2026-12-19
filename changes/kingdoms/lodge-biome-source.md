# Adventurers' lodges no longer break the chunks they stand in (for real this time)

- The last fix still asked the chunk for the lodge corner's biome when it lay close by, and that chunk isn't always ready: two of the Deck's new-world chunks failed again. While land is being made, the lodge's wood and stone now always come from the world's biome source, which never needs a chunk (`TavernLodges.Reskin.biomeAt`).
- Built; not played.
