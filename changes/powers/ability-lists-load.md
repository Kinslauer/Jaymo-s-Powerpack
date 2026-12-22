# Eight powers' abilities load for strings again
- The ability lists of Chrono, Ember, Gravity, Nanite, Resonance, Web, Z Fighter and the heritage blood moves never loaded:
  some of their moves name two code files, and the reader took only one, so it dropped the whole list. The game
  didn't know those abilities' place or speed in a string. The reader takes a list now.
- A game test fails if any move file doesn't load.
- Classes: MoveData, MoveDataTests. Built and game-tested; not played.
