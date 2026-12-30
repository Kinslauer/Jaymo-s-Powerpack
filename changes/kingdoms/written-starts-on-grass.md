# The guided first hour, the way-hut and wayside inns can stand on grass
- **A guided first hour finds its house a site**: on the Deck (2026-12-30) one looked for seven minutes and found nowhere, until the player skipped to the wild. The check for natural ground went by `#minecraft:dirt`, which in 26.3 holds no grass, podzol or mycelium, so one grass block turned a whole site down. It goes by `#substrate_overworld` now, as `Castle.natural` does.
- The same check sites the way-hut, the Last Lantern, the burned village, wayside inns and caravan halls, so expect more of those on grassland. An inn's path is laid over grass too.
- Yard grass no longer counts as part of a written start's build when it's asked whether the build still stands.
- When a written start finds no site, the log says why: too steep, by a town, or which blocks it wouldn't stand on.
- Classes: `WaysideInns` (`natural`, `groundY`, new `groundTop`, `path`), `WrittenStarts` (`site`, `frame`); game tests `NaturalGroundTests`.
- Built; the game tests weren't run here, and nobody has played it.
