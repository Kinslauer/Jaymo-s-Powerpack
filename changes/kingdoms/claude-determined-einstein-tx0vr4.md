# falling block sounds by material, speed and fall
- **Landing strikes**: every falling block that lands (a building brought down by a blast or fire, loose logs from a
  burnt-out wood, sand, gravel, rubble) now makes a sound. Vanilla's land silently, and Kingdoms played the same zombie-door crash
  at the same pitch for every collapse. The sound comes from the block's material (wood, stone, metal, glass, loose earth or
  soft), built in layers from the block's own break, hit and fall sounds plus others of its kind, so spruce, brick and
  deepslate each sound different. How fast it hit sets the volume and lowers the pitch: a one-block drop is a quiet,
  high clatter; a block off a tower's top booms. A long fall (up to 16 blocks for the full effect) brings in a heavy thud.
  Burning blocks crackle and hiss as they land.
- **Many at once**: blocks landing in the same 4x4x4 cube in one tick strike as one sound, louder and lower the more there are,
  so a falling house roars and can be heard further off instead of firing hundreds of clicks. At most 10 strikes play a tick
  (the loudest).
- **Giving way and tree crashes**: the moment a building gives way (Collapse) uses the material most of it is made of,
  low and groaning, louder for more blocks, crackling when it's fire. A falling tree's crash (FallingTree) uses its wood,
  log count and tip speed, with leaves when it has a crown. A hanging tree dropping loose (LooseWood) groans by its wood.
- Anvils and pointed dripstone keep vanilla's own landing sounds. Vanilla sound events only, no new audio files.
- New: `FallSounds`, `mixin/FallingBlockLandMixin` (disasters mixins). Changed: `Collapse`, `FallingTree`, `JaymosKingdoms`.
- Not fully built: Gradle couldn't fetch its dependencies in the cloud session. `FallSounds` and the mixin compile against
  the 26.3 jar and Fabric API; the `Collapse` and `FallingTree` edits type-check (the only errors there were Loom-only
  attachment methods). Not played.
