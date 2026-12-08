# written starts no longer wait for ever
- **Written starts keep their land**: one was at try 300+ on the Deck, waiting on 6 chunks of land every try. Each try
  drew a new spot, a new build and a new turn, so its site search slid onto new land each time and only 6 chunks were
  made a try. Now the spot, build and turn are kept for every try (`LifeStory.Wanted#writtenNear`, `writtenDef`,
  `writtenTurn`), and all the land its site search looks at (the build plus 24 blocks round, at most about 25 chunks) is
  made in one wait (`WrittenStarts.site`, `wantArea`, `Wanted#wantAll`). If that land holds no level site, another spot
  and build are drawn (`Wanted#forgetWritten`).
- Built; not played.