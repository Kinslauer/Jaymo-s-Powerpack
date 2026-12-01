# Darktide shadows take orders, trade places and keep their shape
- **Send them in, call them back**: sneak + Z with risen shadows up (no corpse in the sights, out of water) sends every risen shadow at the creature you look at (32 blocks) for 20 s or until it falls; at nothing, they break off and come to heel, and a second call within 2 s sinks them all back into the dark (not lost).
- **Trade places**: Undertow (V) aimed at one of your own risen shadows swaps you with it, anywhere; same Flow and cooldown.
- **Shadows keep their shape**: a risen shadow or a hollow never converts (no drowned zombie, no struck pig or villager, no frozen skeleton); piglin and hoglin shadows never zombify.
- **Mounts and pets**: horse, donkey, mule, camel and llama shadows rise tamed to you (saddle and ride; ridden, it follows no one); wolf, cat and parrot shadows rise as your pets.
- A risen Wither shows no boss bar.
- **The master's presence**: ascended, your risen within 10 blocks get hidden Resistance I and Regeneration I.
- Ideas from ShadowsZ (All Rights Reserved, ideas only). Classes: `DarktideTide` (`order`, `aimedRisen`), `DarktideMoves.undertow`, `DarktidePower.keepsShape`; mixins `DarktideKeepShapeMixin`, `DarktideKeepShapeTrackerMixin`, `DarktideWitherBarAccessor`.
- Built; not played.
