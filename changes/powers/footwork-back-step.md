# Arsenal Footwork: back step on S + F
- **Back step**: in the Footwork stance, holding back (S) while pressing the guard key (F) now steps through a rift 8 blocks straight back from where you face, level with the ground and stopping short of any wall, still facing the same way. Plain F is the rift step as before (over the lock-on or aimed foe's head, else 8 blocks where you look). Both are the same step, so they share its charge (once till you touch the ground or step off a foe's head) and its half-second cooldown, with the same rifts and sound.
- `ArsenalFootwork.step` reads the held keys (`getLastClientInput`) and picks `back` or `destination`. The other stances' F moves and the plain guard are unchanged.
- Built by the PR checks only; not played.
