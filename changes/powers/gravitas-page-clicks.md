# the Gravitas page's clicks work: pick from a list, clear a key, Defaults
- The page (H, Powers, for a Solmeri) read the mouse buttons by their old numbers. Minecraft 26.3 counts the left button as 1
  and the right as 3, so a left click emptied the key and a right click stepped to the next move.
- **Left click** on a key opens a drop-down of every move unlocked, a lodestone's magnet moves too, with the key each one
  sits on now. Picking one that is on another key swaps the two. It scrolls when it's long, opens upwards when there's no
  room below, and closes on Esc or a click outside it. **Right click** leaves the key empty.
- **Defaults**, at the top right, puts every unlocked move back on the key it started on: the layout learning the moves or
  `/unlockall` gives.
- `PowerScreen` (the page), `GravitasKit` (`DefaultSlots`, `defaults`, `placed`; a move the server doesn't know is turned
  away), `GravitasSlotTests`.
- Built and game-tested; not played.
