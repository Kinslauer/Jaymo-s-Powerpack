# Vanilla+: Particle Core's async particle ticking switched off once per install
- **Particle Core** ships in Vanilla+ with `asynchronousTicking = true`. Make Bubbles Pop spawns particles from inside a
  particle's tick, so on Particle Core's spare threads it reached the level's random off the game thread and C2ME logged
  "ThreadLocalRandom accessed from a different thread" until Particle Core turned async off by itself (Andy's
  optimization picks, 2026-12-18, row v1).
- New `client/compat/ParticleCorePreset` (preLaunch, client only): once per install, when
  `config/particle_core_config.toml` exists, it sets `asynchronousTicking = false` and leaves culling and every other
  option alone. Particle Core reads the file after preLaunch, so it counts from that start. Marker
  `config/jaymoskitchen-particle-core-sync-v1`; a player's own later change is never touched.
- Does nothing when Powers is loaded (the main pack sets this from Powers) or when Particle Core isn't installed.
- Built; not played. Reaches Vanilla+ with the next 26.4 Kitchen jar.
