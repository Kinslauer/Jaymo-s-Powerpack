# Grand castles: a castle beside every new capital, pattern-book castles in castle towns, portal room a vault
Andy's castle picks c1-c3 (2026-12-19).
- **A castle for every new capital** (c1): when an Epic town becomes a kingdom's capital, a real castle is now raised
  beside the town for the king, instead of the king taking the town's largest building. It is picked by the land from
  the castles we carry (ATi's, Fall Hall, the pattern books' castles) and sized to the town: at most three quarters of
  the town's widest span across (40 at least, 128 at most). In the biggest towns the castles 96 across or more are tried
  first, so The Lost Castle (116 across, plains, taiga and snow) seats the kings of the greatest towns. Its site is the
  flattest, least built-on land beside the town, looked for out past the town's edge if the land nearer is built on.
  The town's buildings stay as they were (its church stays a church); its largest building that isn't a church becomes
  the storehouse. Where no castle will stand, the largest building takes the seat as before. A castle town (one made
  with its castle) keeps its own castle.
- **Pattern-book castles get a throne**: a pattern book's castle raised as a seat now gets its throne, banner, panic
  room and archers' posts on its main floor, as the other castles do (before, the king stood in the middle of it).
- **Castle towns draw pattern-book castles too** (c2): the castle at the heart of a castle town may now be one of the
  shipped pattern books' castles for the land (The Lost Castle included), up to 128 across, besides ATi's, Grim's and
  Fall Hall. Its gate faces the town square.
- **The Lost Castle's portal room becomes a vault** (c3): wherever a castle stands as someone's lived-in seat, its End
  portal frames are laid as carved stone bricks with a chest in the middle of the ring, and stone that hid silverfish is
  plain stone. A wild lost castle (coming next) keeps its frames.
- A seat is never raised where a player stands (a site with a player on it counts far worse), so nobody is walled in.
- Raising The Lost Castle places about 115,000 blocks at once when the capital is founded: expect a short hitch then.
- `GrandSeats.beside`, `Library.raise` (size cap, throne, `lived`, `vault`), `Library.whole` for world generation,
  `SeatCompounds.BookCastle` (new piece `jaymoskingdoms:seat_book_castle`), `KingdomEvents.foundIn`, `Castle.site`.
- Built; not played.
