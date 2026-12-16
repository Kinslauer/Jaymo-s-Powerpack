# Screen motion - windows that move on slide and flash
- **Key clash window**: when one clash hands over to the next, the new window slides in and its edge flashes gold, so Keep both or Unbind never looks like it did nothing. The header counts the run ("Caps Lock · Clash 2 of 4"); when one of three or more moves leaves, the rest slide into place. The unbound-key question does the same when one follows another.
- A key named by a single mark reads as `The "." key` instead of a bare ".", and a mod's key group with no name (`key.category.vectorbots.key`) shows the mod's name.
- **Settings > Screen motion** (on by default): off, every screen that moves on changes at once. Kept as `config/jaymospowers-screen-motion-off`, read by Kingdoms and Vanilla+ too.
- Shared helper `client/ui/ScreenMotion` (Slide, Flash; 0.2 s ease-out slide, 0.55 s flash). Cost: a few fills and a pose push per open screen, nothing in the world.
- Built and compiled; not played.
