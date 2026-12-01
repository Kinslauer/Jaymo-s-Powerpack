# Darktide: the blade blocks, Drown is earned, corpses rise; downed GeckoLib mobs lie down
- **Block**: the guard key no longer also swaps hands when both are on one key (F); the swap took the blade of dark water out of the hand and it dissolved. `GuardKeyClient`.
- **Ultimate**: Drown (C, before ascending) needs all four abilities unlocked. Its chip shows locked until then. `DarktideTide`, `DarktideHud`.
- **Raising**: hold Z on a corpse. Before ascending the body rises at once, one up at a time. A body your own kill already took the shadow of gets up where it lies, ascended or not. `DarktideTide`.
- **Downed**: GeckoLib mobs (ghouls and the rest) are laid on the ground when downed instead of standing. New `DownedGeoEntityRendererMixin`; `DownedPose`.
- Built; not played.
