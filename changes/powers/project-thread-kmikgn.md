# The Within: opening the weapon rack no longer crashes the game
- Fixed a game crash ("Tried to access entity ID before ID assignment") when the rack's string editor drew its copy of
  you: the copy is made only for the screen and had no entity id, and Cube Animals' glow check asks every drawn entity
  for one. Each copy now gets its own negative id, as the other screen figures do.
- `WithinFigures` (`Figure` takes an id, `FIRST_ID`).
- Built; not played.
