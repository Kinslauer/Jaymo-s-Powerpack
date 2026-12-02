# Visceral picks: bodies pile and float face down, shots pin bodies to walls, death throes, legless crawl, Take all
- Andy's Visceral picks (second pass), Kitchen side:
  - **Bodies pile up**: a corpse lies on the bodies under it (their ragdoll points are solid to it) instead of sinking through them; the body underneath doesn't feel the one on top, so they never shove each other about (`LevelRagdollWorld.bodiesUnder`).
  - **Bodies float face down**: a person's body in water floats with its trunk high and its arms, legs and head hanging under, and rolls over until its chest faces the bottom (`RagdollBody.floating`; ragdoll_sim checks 8 bodies, face up and face down, all end face down).
  - **A shot pins the body to a wall**: an arrow, bolt or thrown spear (anything flying as an arrow) of at least 7 damage that kills something standing with a wall within 1.2 blocks behind it nails the corpse to that wall, as the Archer's pins do, until someone pulls it down (`WallPins`). Not players.
  - **Death throes**: a person dying on their feet staggers about half a block along the killing blow, a step on each foot, before going over, then twitches two to five times once down (`KeelOver`, `CorpseRagdoll.twitch`).
  - **A mob that loses a leg crawls on**: a mob built like a person with a leg cut off stays down crawling on its arms for as long as it lives (`LegShots.legless`).
  - **Take all**: a body's loot screen has a Take all button that moves everything that can be taken into your inventory (`CorpseLootMenu.TAKE_ALL`). No chat line about where your body lies (Andy's note).
  - **Shoulder to hip**: a corpse cut from shoulder to hip keeps that cut (`Corpses.missingParts`, `CorpseEntity.PART_RIGHT_DIAGONAL`), and can't be dragged by the shoulder that went.
- Built; not played.
