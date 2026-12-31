# Jaymo's Tinkering: MODLOG

Tinkers' Construct 3 and Mantle (by SlimeKnights; Tinkers' Construct was started by mDiyo), ported to Minecraft 26.3 on
Fabric. What differs from the originals, and what was checked: `PORT.md`. Entries are added by the release step
(`changes/README.md`).

## 0.1.1 (2026-12-24): the real Tinkers' Construct is in the pack (#4107)

- Jaymo's Tinkering now ships with Jaymo's Powers, Kingdoms and Kitchen: Tinkers' Construct by SlimeKnights (started by
  mDiyo), ported with mDiyo's blessing. All of its materials, tools, armour, modifiers, the smeltery and foundry, slime
  islands, gadgets and six books.
- Copper tools and armour, copper golem statues, copper horse armour and all nautilus armour melt.
- Other mods can say what goes in a station and what a cast leaves (`com.jaymostinkering.api`), and spare a player from hot
  walls.
- The first book is crafted, not handed out.

## 0.1.2 (2026-12-25): Land made on an empty server no longer stays in memory (#4110)

- Every smeltery part, casting table and chest of ours in newly made land was kept in memory after its land unloaded, for as long as nobody was in that world. They're let go with the land now.
- `FreshBlockEntities`, `LevelFreshBlockEntitiesMixin`, `NeoEventHooks`.

## 0.1.3 (2026-12-25): The server no longer keeps made land in memory for waiting villagers (#4114)

- **Memory**: every mob made with new land remembered the whole piece of land it was made in until it joined the world.
  Villagers and zombie villagers of a new village wait for MCA to swap them, and with nobody near they waited for ever, so
  making the map ahead of time filled the server's memory until it stopped (twice on 2026-12-24). They now remember
  only the world itself (`MobFinalizeSpawnMixin`).
- Found in a memory dump of the Deck server, where about four in five of the chunks held were held this way. Game test:
  `readiedMobsKeepNoLand`. Not yet run through a long pre-generation.

## 0.1.4 (2026-12-31): ichor geodes stay in reach (#4592)

- Ichor geodes looked 24 blocks out, further than the land being made reaches (3,781 log warnings in four days). They now look
  16 out like the other geodes and amethyst; their size settings are the same.
- Not played.
