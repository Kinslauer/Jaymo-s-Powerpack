# Sound mods set so a sound starting doesn't hitch the game
- **Sound settings** (`client/SoundPreset`, once per install, marker `config/jaymospowers-sound-lag-v1`): Andy's spark
  profile of every thread (kes8vUC0Pm) showed what keeps tripping `SoundStall`. Sound Physics Remastered works out each
  new sound's echo on the sound thread (32 rays, 4 bounces each), and the game's request for a channel waits behind that
  work: 1.9 s of waiting in one minute. It is now on 16 rays and 2 bounces, the lowering its own config suggests for lag
  when sounds play; echoes are a little less exact. ModernFix's "dynamic sounds" threw unplayed sounds out of the cache
  on the game's thread, each one waiting on the sound system (1.76 s in that same minute); it is now off, so sounds stay
  loaded as in vanilla. ModernFix reads its file before any preLaunch, so that half takes effect from the second start.
  Only those keys are written; later changes in either mod's settings are kept.
- Built; not played.
