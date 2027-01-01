# the server no longer stops for land that isn't made yet, and says so while it is stuck
- **Carried a long way off** (a teleport, a portal), you no longer hold everyone still while your new land is made. The checks for
  balancing on a fence, the lava shell, the bonebond vat, hot walls and the fitting chair wait until it is there.
- The game also kept asking about the block you **last** stood on, in the land you had left: one such stop was 119 s. That block is
  let go of once its land is gone.
- **What a player is in** (a ladder, a vine, air) is air for the server until their land is made. The fast run's look at it after
  each teleport or death held the server still for up to 29 s. `LandUnderInBlockMixin`.
- **The best day** of a sleeper on the Unburied is made ready as you walk up to them (16 blocks). If its land isn't there when you
  put a hand on them, you drift off beside them until it is, and walking away ends that. It held everyone still for 125 s before.
  `BestDay.ready`, `BestDay.drift`.
- **Building shapes**: the server no longer waits for the shape world generation is reading when it asks for another (a village
  choosing its houses stopped it for 12 s, explorer maps for 30 s over one run). `TemplatesApartMixin`.
- **The wind valley's wind** waits for your land to be made before it asks where you are (it held the server for 12 s). `EdenWind`.
- **Unloaded Activity** and **Stormie Spiders** no longer wait for land still being made at the edge of what's loaded.
- **The stall watch sees every stop.** It timed only the tick, so a stop between ticks (a console or RCON command, chunk work) was
  never logged: two of over three minutes went unseen in the crew's first full run. It now watches the server's whole loop, says
  `[stall] ... still stuck after` at 10 s and again each time that doubles, and a long stop's looks cover all of it, not its first 40 s.
- Cost: the watch reads one number ten times a second off the server thread; the land checks are a few chunk lookups a player a tick.
- `StallWatch`, `LandUnder.letGo`, `Loaded.under`, `UnloadedActivityGroupMixin`, `StormieSpidersLoadedMixin`. Game test in `LandUnderTests`.
- Type-checked, and the stall watch tried on a stand-in server loop. Not built with Gradle, game tests not run, not played.
