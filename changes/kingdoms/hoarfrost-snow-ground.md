# Hoarfrost picks 3: drifts, snowy crowns, powder, lamp melt, wind chill
- **Drifts** (`disasters/SnowGround`, after Hoarfrost by Pocky, MIT; our own code): while it snows (grade snow or harder), snow already lying in the lee of a hill, wall or wood gains layers, up to 7 at the calmest spots; on an open crest in a strong wind it's swept back down to 2 layers with a puff of powder. Six spots round each player are looked at every half second.
- **Snowy crowns**: brushing through, bumping into or landing in leaves in snowy land shakes the snow off the crowns round you, and it comes down as falling snow (`FallingBlockEntity`). The snow-cap texture on leaves isn't made (no new art); the snow the game already lays on tree tops is what falls.
- **Powder**: blasts over snowy ground throw up a cloud of powder (`ServerExplosionMixin` -> `SnowGround.blast`); running players kick it up behind them, and gusts lift streams of it off open snow (`client/disasters/SnowPowderClient`).
- **Lamps**: snow in block light 9 or more melts a layer at a time (`SnowLampMixin`); the game only melted it right beside a light.
- **Wind chill** (`Calamities.windChill`, through Kitchen's body heat): out in the wind where it's cold enough to snow, up to -15 body heat in a gale, less in the lee, none under a roof.
- Fence-post caps left out: the game's snow can't sit on a post.
- Compiled; not played. Drift depth and odds, the lamp light level and the chill are first guesses.
