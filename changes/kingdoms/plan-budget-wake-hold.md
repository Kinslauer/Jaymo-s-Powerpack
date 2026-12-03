# Town building plans and village wakings no longer hog the server
- **Server freezes**: a town looking for a place to build tried every building, three designs each and up to 700 sites
  a design, in a single tick: several hundred ms on the Deck when nothing fit, again every few minutes. It now looks
  for at most 8 ms a turn and goes on from where it stopped a second later; all towns together take at most 12 ms of a
  tick, and each town plans on its own tick instead of all at once. A site found over several turns is checked again
  before building starts, in case another town claimed it meanwhile. Commands, town needs, storm cellars, Grim sites
  and a new kingdom's farm still plan in one go.
- **Village wakings** (kingdoms raised in far towns without a visit) wait while anyone is telling their life story,
  setting out, or just arrived with the land round them still being made, and for a minute after; they begin no new
  town and found no kingdom while the server is behind. The search for a far town for a lone castle waits the same way.
- Planner (Result, SiteSearch, Search, searching), Construction.plan, TownWakes (arriving, behind), ArrivalGround.busy,
  EpicTowns.seekTick.
- Built; not played.
