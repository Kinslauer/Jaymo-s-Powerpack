# see your own moves from outside - in first person, a showy move is watched from beside you for a moment
- **The move camera** (Andy, 2026-12-31: "I like the freecam shots ... that should happen during gameplay for certain moves so players can
  see their animations if they play in first person. and it can be toggled off if they always want the FPP"): in first person, these
  moves are seen from beside you, and your own eyes are back as they end (`client/MoveCamera`, `combat/MoveView`).
  - Arsenal: Million Stab, Dance Macabre, Real Impact, Fireworks, Gun Stinger, Honeycomb, Rain Storm, Mustang's vault.
  - Darktide: Wheel Kick, Starfall, Earth Shatter, Deep Stinger.
  - Anyone: the two-weapon blow (F + left click with a blade in each hand).
  - Another move is added with one line in `MoveView.MOVES`.
- **The switch**: Settings, Camera and motion, "See my moves". Films on None and Reduced motion leave it out as well.
- It stands about 3.6 blocks to your right, or your left with no room there, and not at all in a tight place. Aim and keys are as they
  were, and it never goes behind the way you faced. A blow taken, Backspace (Skip Film) or changing your view ends it at once. At least
  1.5 seconds pass between two.
- Cost: one small packet a move, only to whoever threw it, and a few short ray casts a frame while it's on.
