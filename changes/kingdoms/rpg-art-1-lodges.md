# the four hunter lodges' own armour, medallions and glyph stones
- The hunter lodges' armour has its own art in place of the flat placeholders, icons and worn, with raised 3D pieces:
  Glassmere's hooded robe and mantle, Redthorn's laced leathers with a face scarf, thorns and knives at the belt, Ironbarrow's
  flat-topped great helm and heavy pauldrons, Greyfell's mail under a surcoat and a wolf's pelt. A journeyman's set is plain
  and bound in hide, the adept's is edged in silver and gains a piece or two, the master's is edged in gold with the whole
  harness.
- New pictures for the four lodge manuals, the four medallions and the ten glyph stones.
- Any armour piece can now wear raised pieces: `ArmoryLayer` reads `armory/worn_shapes.json` (item, shape, texture) beside
  the Armory's sets, and bakes a shape for a renderer only when someone it draws first wears it. Per frame it costs one lookup
  for each worn piece and one model for each piece that has a shape.
- Drawn by `tools/rpg_art` (`lodges.py`, `kit.py`, `preview.py`); `tools/gen_hunter_lodges.py` is gone.
- Built; not played.
