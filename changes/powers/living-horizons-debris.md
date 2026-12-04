# Living Horizons debris off; a stuck sound thread no longer freezes the game
- **No more debris on the ground**: Living Horizons' dry twigs on the forest floor and its tiny mushrooms under thick
  crowns are switched off (Andy: "the living horizons debris should be removed"). They were client-side particles that
  couldn't be picked up, like its pebbles, shells and fallen leaves, which were already off, so it now lays nothing on
  the ground. Its twigs on tree trunks, grass tufts and mini flowers stay. Done once per install on its own marker
  (`config/jaymospowers-living-horizons-debris-v1`) in `client/LivingHorizonsPreset`; the player's later choices in its
  settings (K) are kept.
- Built; not played.
- **A stuck sound thread no longer freezes the game**: every sound that starts used to wait on the game's thread for the
  sound thread to hand it a channel. Andy's spark profile of the same clip (tlVHvAZYLt) caught the game frozen about
  3 seconds in 38 doing just that, in freezes of up to 2 seconds; his headset was dropping out around then (the game
  switched audio device a minute later) and the PC was nearly out of memory. Now a sound waits at most 50 ms; past
  that it isn't played, its channel is stopped and given back by the sound thread when it comes, and new sounds are
  skipped at once until the sound thread catches up. Logged once a session ("The sound thread took over 50 ms...").
  `client/sound/SoundStall`, `SoundStallMixin` (wraps `ChannelAccess.createHandle` in `SoundEngine.play`). Built; not
  played; the freeze itself wasn't reproduced here.
