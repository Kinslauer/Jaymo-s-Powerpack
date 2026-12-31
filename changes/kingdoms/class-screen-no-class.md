# the class screen no longer crashes with no class picked
- **Class screen**: opening it before you had picked a class (a heritage but no class yet) could crash the game, and again
  every time you joined, since it opens by itself then. The list of classes was asked where "nothing" stands in it, which
  Java's fixed lists answer with a crash. It now opens with nothing marked (`ClassScreen.rowOf`).
- Built; not played.
