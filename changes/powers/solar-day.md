# Each far world keeps its own day, and the sea follows the Pale Moon
- **Far worlds' days** (`docs/Solar-Day-Plan.md`, step 1; Andy, 2026-12-06): the Pale Moon's day is the moon's eight
  phases (80 minutes of light, then 80 of dark; noon on home's full-moon midnight), the Verdant World's 46 minutes and
  46, the giant's ring about 2.2 home days, Rustfall's 3 minutes and 3, Glacia's 3.4 and 3.4. Sun, sky light, mobs,
  monsters burning and beds there follow it (the game's day timeline stretched, `tools/gen_far_days.py`). The Verdant
  World, the ring, Rustfall and Glacia each run on a clock of their own, so sleeping there wakes at that world's
  morning and leaves home's time alone; the Pale Moon stays on home's clock.
- **The tide** (`core/Solar`; Andy: the Pale Moon's "proximity should actually change tide for darktide's abilities"):
  two high waters a moon day, spring tides at new and full moon, neaps at the half moons, the moon swinging between 850
  and 950 blocks on a 7.4-day cycle, and king tides (a spring tide with the moon near its nearest) about every 48 home
  days. The Verdant World's sea stands high under its giant; Rustfall and Glacia have only a small sun tide.
- **Darktide reads it** (`DarktideFlow`): moves reach 1x at mid-tide and below, 1.25x at a spring high, up to 1.4x at a
  king tide; Black Tide rolls 1.15x farther on the flood and Undertow reaches 1.15x farther on the ebb; Flow in water
  up to 1.5x at high water, all Flow 1.25x at a king tide. High tide (looks, the spring-tide big moves) is the water at
  0.6 of a spring high or more. Darktide's nights follow the world's own day.
- Underwater light beams lean with the world's own sun (`WetClient`).
- Built; checked the tide model in a small harness (two high waters a moon day, king tides every ~48 days, the moon's
  place equal to Kingdoms' `SunMoon`) and the timelines against the game's keyframe rules. Not played, and no server boot.
