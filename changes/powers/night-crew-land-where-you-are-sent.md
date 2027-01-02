# The land comes when you are sent far across a world

Sent a long way off within the same world, onto ground nobody had been to yet, you could fall through empty sky for good: the land never came, however long you waited. It happened to our test player on Hivemere and on Ommer, and could to anyone moved far at once by a teleport, a fast way or a wake-up place in land that isn't made yet. Now the land is asked for the moment you arrive, and comes in about a second.

- Until it's there you hang where you were put, instead of dropping through nothing, and the bar under your crosshair fills as the land round you comes in.
- Why: the server takes no step of yours onto land that isn't made (`LandUnder`, so that fast flight doesn't stall everyone), and the game only asked for the land round you as it took a step. So each waited for the other. `LandUnder.ask`, `LandUnderTickMixin`, `TerrainAhead`.

Played in a cloud test game: five new places on four outer worlds, land after 1.2 to 1.4 seconds each; before, most such jumps got none in 14 seconds, and one none in over a minute. Game test `LandUnderTests.landWherePlayersAreSentComes`. Not tried while riding, nor on the Deck. The bar wasn't looked at on film.
