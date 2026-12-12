# Traders no longer restock or double their offers when the world is reloaded
- **Fences** lay out their stock once a game day, even across a reload. Before, the day they last stocked was only kept in memory, so leaving and rejoining (or a server restart) gave a fresh stock and reset everything you had bought out.
- **Street crooks** in a hotbed city add their buy rows (Pmeh, shash brick, forged papers) once. Before, every restart added the same rows again, so a crook's trade list grew longer each time.
- **Cloudwrights, sky whalers, ambrosia farmers** (`SkyTrades`) and the **steam town's aeronauts, tinkers and engineers** (`SteamTrades`) restock once a game day, kept across a reload, instead of restocking every time the world loaded.
- The day is now saved on each trader (`Underworld.STOCKED`, `SkyTrades.STOCKED`, `SteamTrades.STOCKED` attachments); a crook's rows are added only when its offers have no shash brick row yet.
- Built by CI; not played.
