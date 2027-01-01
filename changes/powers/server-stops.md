# the server no longer stops for land that isn't made yet, and says so while it is stuck
- **Carried a long way off** (a teleport, a portal), you no longer hold everyone still while your new land is made. The checks for
  balancing on a fence, the lava shell, the bonebond vat, hot walls and the fitting chair wait until it is there.
- The game also kept asking about the block you **last** stood on, in the land you had left: one such stop was 119 s. That block is
  let go of once its land is gone.
- **Unloaded Activity** and **Stormie Spiders** no longer wait for land still being made at the edge of what's loaded.
- **The stall watch sees every stop.** It timed only the tick, so a stop between ticks (a console or RCON command, chunk work) was
  never logged: two of over three minutes went unseen in the crew's first full run. It now watches the server's whole loop, says
  `[stall] ... still stuck after` at 10 s and again each time that doubles, and a long stop's looks cover all of it, not its first 40 s.
- Cost: the watch reads one number ten times a second off the server thread; the land checks are a few chunk lookups a player a tick.
- `StallWatch`, `LandUnder.letGo`, `Loaded.under`, `UnloadedActivityGroupMixin`, `StormieSpidersLoadedMixin`. Game test in `LandUnderTests`.
- Type-checked, and the stall watch tried on a stand-in server loop. Not built with Gradle, game tests not run, not played.
