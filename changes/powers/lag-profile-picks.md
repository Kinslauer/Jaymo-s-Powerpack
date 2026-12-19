# lag picks from Andy's Dec 19 spark profile: shorter sound waits, no geysers, lighter Soft Imprints
- **Sound waits**: a sound now waits at most 10 ms (was 50) for the sound thread before it's skipped, so a sound thread
  that's behind costs a skipped sound instead of a stutter. The Dec 19 profile (Z6TOyWNoRh) spent 4 s of 200 in these
  waits (client/sound/SoundStall).
- **Subtle Effects geysers off**: flame, smoke and bubble geysers no longer appear. Their check ran on every block the
  random display tick visits and cost 1.7 s of the profile. Fireflies and biome dust stay (NoGeysersMixin, @Pseudo,
  nothing without Subtle Effects).
- **Soft Imprints lighter**: set once per install, mobs are tracked within 48 blocks (was 257), at most 24 (was all), and
  the first-person body snapshot is taken every 20 frames (was 12). It was 6.2% of the main thread (PerformancePreset).
- Built; not played. Not measured yet: the re-profile comes after Andy plays on this build.
