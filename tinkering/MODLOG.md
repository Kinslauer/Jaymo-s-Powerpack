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
