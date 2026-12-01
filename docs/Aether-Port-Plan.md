# Porting The Aether's mobs into ours (2026-11-29)

## Picking this up
- **Andy's picks page**: https://claude.ai/artifact/X7ZavaSkLszYdYgSw1yjfc (private to Andy). Picks are in its database:
  `ArtifactData` `get` of collection `picks`, doc `andy` (`picks`: row id to answer, `notes`: row id to Andy's note).
- **Source to port from**: The Aether, https://github.com/The-Aether-Team/The-Aether, branch `1.21.1-develop-fabric`
  (package `com.aetherteam.aether.entity`). Its code is LGPL-3.0, its textures, sounds and JSON models All Rights
  Reserved. Same rules as the Aether II port (`docs/aether.md`, "Mob models from The Aether II"): take Java only, keep a
  header on each ported file naming the file it came from and what changed, paint our own skins, make our own sounds.
- **Grab one patch from "Next", in its own worktree and branch.** Each touches its own mob's classes, so two can run at
  once (at most 2: `big-patch-tracks`). Patch 5 (Valkyries) is a quest line: plan it with Andy through `new-gameplay`
  first.
- **Read their code mob by mob before building one.** The page's descriptions were written from how The Aether plays.
- A full port of the whole mod to 26.3 was looked at and not chosen: 826 Java files, its libraries (Nitrogen, Cumulus,
  Porting Lib, Accessories) have no 26.x builds, and its art can't ship.

## Picks (all as of 2026-11-29)
Everything was picked **Port**.

| Row | Pick | Andy's note |
|---|---|---|
| Valkyrie | Port | "They should be hostile MCA, unless you do an overworld quest and earn the queen's favor" |
| Valkyrie Queen | Port | "hostile, until you do a quest for her early game on the overworld. a named valkyrie warrior should be findable somewhere living in the village, and talk with her should start the quest to find a dungeon and get her medals." |
| Sun Spirit, Fire Minion | Port | |
| Classic Sentry | Port, as well as the Aether II sentries | |
| Whirlwind, Evil Whirlwind | Port | |
| Cloud Minions | Port | |
| Parachutes | Port | |
| Dart shooters | Port | "we have a blowpipe" |
| Skyroot boat and chest boat | Port | |
| Thrown weapons (Lightning Knife, Hammer of Kingbdogz) | Port | |
| TNT Present | Port | |
| Moa | Spawn in the open, more nests, and port The Aether's moa | |
| Phyg | Raise the spawn weight, and port The Aether's phyg | "raise all of them to equalize so aerbunnies arent as dominant" |
| The "aercloud" AI | Picked Zephyr, then withdrawn: "forget the zephyr, i was mistaken" | |
| Classic Aerwhale and Zephyr looks | Port as an option | |

## Built
1. **Spawns** (this branch): phyg, flying cow and sheepuff from weight 1 to 14, level with the aerbunny, kirrid, burrukai
   and taegore. Moas spawn in the open (weight 8, groups of 1-2: Claude's number, not The Aether's), and nests went from
   one chunk in 14 to one in 6, with a grown moa guarding 60% of them (was 35%). `AetherAnimals`, `MoaNestFeature`,
   `placed_feature/moa_nests.json` and `tools/aether_world_features.py`.

## Next, one patch each
2. **Moa and phyg**: their `Moa`, `Phyg`, `WingedAnimal`, `MountableAnimal` next to ours.
3. **Whirlwinds**: `AbstractWhirlwind`, `PassiveWhirlwind`, `EvilWhirlwind`.
4. **Classic sentry**: `dungeon/Sentry`.
5. **Silver dungeon, Valkyries and the queen.** Andy wants Valkyries as MCA people (MCA is in the pack, `build.gradle`),
   hostile until an early overworld quest: a named Valkyrie living in a village starts it, sending you to find the dungeon
   and the queen's medals. That's a quest line and a dungeon, so plan it on its own before building (`new-gameplay`).
   Unknown yet: how MCA villagers can be made hostile and given wings.
6. **Gold dungeon**: Sun Spirit and Fire Minions.
7. **Item entities**: cloud minions (Cloud Staff), parachutes, dart shooters (check how they sit beside our blowpipe),
   skyroot boats, the Lightning Knife and hammer shot, TNT Present.
8. **Classic looks** for the aerwhale and zephyr, as a choice.
