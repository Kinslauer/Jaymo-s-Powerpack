# the interact key has nothing while a Kingdoms film plays

- For the lore films of Jaymo's Kingdoms (Andy, 2026-12-23: "They are hidden on my screen until it ends, so only the
  film's cast is seen"). A film stands you under its camera as it moves through a town, and the key went on picking
  the nearest door, chest or person there: its gold outline flashed at the bottom of a festival shot.
- While a film has your screen the interact key picks nothing: no gold outline, no prompt, and a press does nothing.
  It is back the moment the film ends or is skipped. Without Kingdoms nothing changes.
- Kingdoms says when a film has the screen through the loader's shared objects (`jaymoskingdoms:film_has_screen`, a
  yes-or-no), so either mod still loads without the other.
- Cost: one lookup and one yes-or-no each client tick; nothing per frame.
- Class: client `interact/InteractKey` (`filmHasScreen`).
- Played in a dev game in the cloud: with no film a barrel put beside the player flashes its gold outline; the same
  barrels put in front of the player during the teaser's city shots show none. Not tested: in the full pack.
