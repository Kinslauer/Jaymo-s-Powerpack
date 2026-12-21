# A body lying on the ground stays where it came to rest
- Andy (Reason, 2026-12-21): "Corpses still drift after hitting the ground and fly off", one body alone.
- A sleeping body looked every 2 seconds for ground gone under it by stepping its physics once. Each of those steps let it settle a hair, often enough to wake it, so it shivered awake and crept on. Replayed off-game on flat ground, 40 bodies woke about 1,250 times in 5 minutes between them and crept up to 0.23 blocks; on hilly ground about 1,500 times and up to 0.87 blocks.
- Now a body lying on the ground only checks whether the blocks around it changed (`PhysicsWorld#worldChanged`, which nothing called) and isn't stepped (`RagdollBody#step`, `RigidParts#worldChanged`). In the same replay none woke or moved once asleep; with the ground dug out from under them, all of them still fell. A body floating in water, sat against a wall or in the point solver still looks the old way.
- The fling itself didn't show in the replay, so a body thrown off by something else isn't covered here.
- All of Kitchen, so Reason and Vanilla+ alike. Built off-game, not played.
