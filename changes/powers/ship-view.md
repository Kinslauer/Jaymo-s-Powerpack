# Ships: a thin cockpit, the view from behind, and an engine you can hear (space travel, part 2)
- **From the seat**: the frame covers about a tenth of the view instead of a quarter, a thin brass-edged one that leans with the
  ship and swings after your look as the nose comes round. The view leans into turns too.
- **From behind** (the game's own view key): the camera hangs eight blocks back, trails when the ship darts and falls five
  blocks further back as the boost burns.
- **Speed**: boost widens the view, with a jolt as it lights (the game's FOV Effects slider counts), shakes it a little, and
  draws the dust out into long streaks.
- **Sound**: the works tick over while a ship is under way, the engine burns when it pushes, and boost roars over it. All made
  for this (`tools/gen_ship_sounds.py`). Others hear it from the ship. Its fire is drawn out of the bell, longer on boost, none
  with the engine cut.
- **The bars** (speed, boost, shield, hull) moved to the dock right of the hotbar, where they were half hidden behind it, and
  the keys are a short list at the left for the first 25 seconds of a flight.
- **Setting**: "Ship lean and shake" in Settings, camera and motion, from off to 150%. Reduced motion turns it off too.
- `client/.../pod/ShipView`, `ShipEngine`, `FlightClient#canopy`, `pod/ShipSounds`, `ZFighterShipCameraMixin`.
- Cost: one map of loaded ships ticked, three loops a ship under way, at most two spikes of fire a ship (one in low-end mode).
- Built; not played.
