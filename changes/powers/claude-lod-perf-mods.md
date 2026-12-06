# Fast Noise in the pack, for faster world generation
- **Fast Noise** 1.1.3+26.3 (MPL-2.0) and its config library **ZConfig** 1.0.0 join the pack (Modrinth-only, shipped
  in the CurseForge zip's overrides). They make the noise that shapes new terrain faster, so new land loads with less
  lag on the Deck server and in single player. Andy's pick, 2026-12-06, from an LOD performance video; Voxy was left
  out because Distant Horizons already draws the far land.
- Not tested in game: on the first new world, look for odd terrain where Dynamic Waters' rivers and lakes meet the land
  (it adds its own density functions to the overworld's noise, which broke Turbo for Distant Horizons). If it looks
  wrong, take Fast Noise out again.
