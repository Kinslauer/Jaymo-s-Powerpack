# Vanilla+ combat mode: the stance and swings keep showing after a swing or two
- When a swing or a parry handed back to the stance, the blend between them was set up as a fade out, and the
  animation library never takes a fade out off again. Once it had run longer than the clip playing, it hid that clip and
  every one after it. So after a swing or two your guard dropped, your arms hung, and every later blow showed only as a
  plain arm swing, though the blows still landed (Andy, clip 2026-12-11 21-39-30).
- Now the stance blends in from where the swing left your body, and the blend is taken off once it's done.
- Built; not tested in game.
