# Cheaper night sky and sun shadows each tick
- **Night sky** (`SkyMath.direction`): a star's direction is worked out straight from its hour angle with plain sine and
  cosine instead of through altitude and azimuth (asin, atan2), giving the same direction (checked to 1e-13 on 200,000
  random stars, times and places). In Andy's spark profile of 2026-12-06 the sky's tick, which does this for every star
  not yet discovered every night tick, took 3% of the game's thread, mostly those two calls. The sky's drawing, the
  armillary sphere and meteors use it too. `Discovery.stopLook` skips its lookups while no star is being counted.
- **Sun shadows** (`SunShade`): known columns are looked at again every other tick instead of every tick (a full sweep
  takes about 3 s instead of 1.6 s), and the shadow quads are rebuilt only when a column or the camera's block changed.
- Built; not played.
