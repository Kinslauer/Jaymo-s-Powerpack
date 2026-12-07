# The loading screen's "Dynamic Waters" progress no longer sticks at 75%
- Dynamic Waters (`ports/dynamicwaters`): a river region's share of the loading screen's "Dynamic Waters: N%" was set
  to 75 while its rivers grew and cleared only when that region was built. Each region is built from its eight
  neighbours' grown rivers too, and the neighbours are only built if a chunk needs them, so they stayed at 75 and the
  screen read "75%" for minutes on a new world (Steam Deck, 2026-12-06) with no river work left. A region's share now
  ends when its growing does (`RiverNetworkBuilder.grow`). Display only; rivers are unchanged.
- Built; not played.
