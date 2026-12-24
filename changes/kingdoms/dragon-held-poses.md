# dragons sit, lie crashed and glide on slow screens too

- Notus and Boreas hold three poses with a clip each: sitting, lying crashed, and gliding with the wings level. Each
  clip was one frame (0.05 s) long. GeckoLib steps straight over a clip shorter than the time between two frames and
  never settles into it, so on a screen drawing under 20 frames a second a sitting, crashed or gliding dragon stood
  in its modelling pose instead, wings spread.
- The three clips are 2 s long now. The poses themselves are unchanged: each is still one held pose.
- Cost: none. The same three clips, longer.
- Files: `tools/gen_fire_dragon_geo.py` (`HELD`), which writes `art/fire_dragon.bbmodel` and the game's
  `fire_dragon.animation.json`. No code changed.
- Seen in a dev game in the cloud, which draws 3 to 7 frames a second: before, Boreas sitting stood stiff with his
  wings spread; after, he sat, and lay low when crashed. Not looked at: gliding, Notus, a screen drawing 20 frames a
  second or more, the full pack.
