# Fiery Combat's stance and swings keep showing after a swing or a parry
- When a swing or a parry handed back to the stance, the blend between them was set up as a fade out, and the
  animation library never takes a fade out off again. Once it had run longer than the clip playing, it hid that clip
  and every one after it, so the stance and swings could stop showing after a swing or two. Vanilla+ had the same
  fault (Andy, clip 2026-12-11 21-39-30).
- Now the next clip blends in from where the last one left the body, and the blend is taken off once it's done.
- Built; not tested in game.
