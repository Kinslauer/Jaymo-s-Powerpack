# gibs: the old chunks are back
- **Old chunks back**: Andy (two clips of bodies blown apart): "we need to go back to our old gibs, these chunks are too uniform and cartoony". The torn 3-8 pixel slabs with pale meat sides (the 2026-12-03 rework) are gone: a chunk is a whole box of the body again (a head, an arm, a leg, a piece of trunk), each its own shape, shrunk to at most 9 pixels, as it was before that rework.
- Kept from that rework: a chunk still wears the skin the body is really drawn with (an old dead zombie's chunks wear its own skin, not the game's zombie skin), pieces still tumble and settle, and soft pieces still drip blood.
- **No squash**: a chunk no longer slaps down squashed and springs back; it lands as it is (organs and gut still squash).
- Classes: `client/corpse/GibRenderer` (whole boxes again, slab code removed), `corpse/Gib` (no squash for chunks).
- Built; not played.
