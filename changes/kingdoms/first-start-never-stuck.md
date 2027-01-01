# a new world's first start no longer hangs on the loading screen on a slow machine
- **The first kingdom is found on a slow machine too**: in a new world with no village near spawn, the first player waits
  while a town is raised for a kingdom to rise in. On a slow machine that could go on for good: each town further out was
  given up on before its land could be made, the next one was begun, and the whole server froze for 10-20 s each time. Now a
  town is waited for as long as its land keeps coming, and the looking no longer stops the server.
- **The town at the spot gets a fair try**: all the ground round the spot is tried for it. Before, loading the town's
  buildings for the first time could use up the time after the first try or so.
- **A trader's second town** is now looked for further out when none will stand near the first, as it was meant to be (for
  ten minutes at most). Before, that was asked once and forgotten.
- When the story opens and what the loading screen shows are as they were.
- `EpicTowns`: `layOut` counts its time (`SEARCH_MS`, 90 s, was 2 s) from the end of its first try, and its log line says how
  many spots were tried, of how many, in how many ms. `foundFar` and `farLeft` look for the next far town on a background
  thread (`TownSearch`, which now takes several towns), and `farLeft` is false only once that search has ended with none. A far
  town is passed over when no more of its 441 chunks have come for `FAR_WAIT_TICKS`, not that long after it was chosen. A
  search or far town nobody asks after for 300 ticks is let go; all of them stop with the server.
- `StoryGround`: a whaler's shore asks for a town on that shore only (`EpicTowns.found`).
- Not measured again, not played.
