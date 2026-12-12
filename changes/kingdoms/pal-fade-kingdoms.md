# NPC animations keep showing after a blended change
- When an NPC's animation changed with a blend, the blend was set up as a fade out, and the animation library never
  takes a fade out off again. Once it had run longer than the clip playing, it hid that clip and every one after it on
  that NPC. Kitchen's combat mode had the same fault (Andy, clip 2026-12-11 21-39-30).
- Now the next clip blends in from where the last one left the body, and the blend is taken off once it's done.
- Built; not tested in game.
