# Fewer starfish, urchins, jellyfish and Fish of Thieves fish; slower sea refill; three Hostile Mobs abilities off
- **Sea life thinned** (Andy 2026-12-11, to cut server work while sailing): starfish and sea urchins come out about a
  quarter as often (one new chunk in four keeps them; the spawner refills one try in four, and not where one is already
  within 64 blocks), and nothing takes their place. Jellyfish and every Fish of Thieves fish are about half as common;
  other fish and swimmers fill the room, so the sea still looks full. Those already out stay.
  `seas/SeaFloorThinning`, `mixin/tweaks/SeaFloorSpawnMixin`, `wild/Thinning`.
- **The sea refills half as fast**: fish, squid, dolphins and other water mobs are spawned on every other tick per chunk.
  How many the sea holds is unchanged. `mixin/tweaks/SeaRefillMixin`.
- **Hostile Mobs Improve Over Time**: levelled skeletons no longer swap their bow for a sword, spiders no longer trample
  crops, and zoglins lose their corruption auras (its own switches, held off every 5 s). Every other ability still grows
  with the world tier. `HostileMobsTiers`.
- Harsh-land monster caps keep their band answer per level instead of asking by reflection every pass (same result).
  `HarshLands.capSteps`.
- Built; not played.
