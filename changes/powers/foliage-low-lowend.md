# lighter plants - Interactive Foliage on Low, off in low-end mode
- **Less plant lag for everyone**: Andy's spark profile (inAtzt3oaX) still had Interactive Foliage at about 12% of every
  frame on Medium. Once per install it now goes to its Low preset (plants bend away from people only close by, on the GPU
  renderer, no rain or storm wind), with waving plants off as in Andy's own game (`config/jaymospowers-foliage-low-v1`,
  `client/FoliagePreset`). Later choices in its settings are kept.
- **Low-end mode turns plants off completely**: no bending (SWAY's `enabled`), no GPU renderer, no wind, no waving. What
  the player had is kept in `config/jaymospowers-foliage-before-low-end.json` and put back once low-end mode is off. It
  reaches the plants on the next start, which the /lowend messages now say.
- Built by PR checks; not played. Whether the mod draws nothing at all with every switch off wasn't checked in game.
