# New land no longer freezes the server
- **TRMT** (trail erosion, our port): the player tick read the ground under a player who had just arrived in land still
  being made (`isLoaded` is also true of a chunk still generating), and that held the server till it was made (19 s on
  the Deck after a /tp past the pregen border). It now skips the tick until the player's chunk, and each side step's,
  is made. `ServerPlayerEntityMixin.trmt$made`.
- The same guard swap (`isLoaded` to `Loaded.made`) in about 60 more server-thread spots across Powers (Z-Fighter
  camps and jobs, web powers, nanites, chrono, tinkering ovens, fishing) and the DynamicWaters port, found by a sweep.
- Built; not played.
