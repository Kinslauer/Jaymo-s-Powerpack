# Chrono leap winds up with rewind and motes
- **Sneak+B (Fast Forward)** no longer leaps at once. For 3 s time rewinds round you: a tape-rewind sound that speeds up, with chimes rising faster and higher, while gold motes spill from you, few at first and more and more toward the end. Each mote hangs where it fell, so you can walk, sprint or Overclock to lay a trail over a bigger area (up to 600 motes).
- When the 3 s are up, **every living thing** within 2.5 blocks of any mote (players, villagers, animals, monsters, mounts) leaps with you, into the future or, from it, home. Everyone lands round you in the same spread they stood in (the nearest spot with room to stand, else the ground's top).
- **Sneak+B again** while it winds lets it go: nothing leaps and no recharge is spent. The 60 s recharge starts when the leap goes. Getting downed, dying or changing dimension also stops it.
- Everyone nearby sees the motes and hears the rewind. The Overclock wormhole's leap and `/future go` are unchanged.
- Classes: new `power/chrono/future/FutureWindUp`; `Future.leap` starts or cancels it. Sound `chrono.leap_rewind` (CC0, Freesound 329715 by Ornitorrinco, credit in `sounds/chrono/CREDITS.txt`).
- Built and compiled; not played.
