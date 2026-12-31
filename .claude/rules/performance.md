---
paths:
  - "src/client/java/**"
  - "kingdoms/src/client/java/**"
  - "kitchen/src/client/java/**"
  - "**/particles/**"
  - "src/main/java/**/*Entity*.java"
  - "kingdoms/src/main/java/**/*Entity*.java"
  - "kitchen/src/main/java/**/*Entity*.java"
  - "**/*Renderer*.java"
  - "**/*Tick*.java"
---
# Frame and tick costs

The long version is `docs/Craft-Guide.md` ("Performance" and the sections on effects and models).

- **The budget.** About 16.7 ms a frame at 60 fps on a player's PC; 50 ms a tick for everything on the server (Andy's
  Steam Deck, 20 TPS). A new system says in its PR what it costs per frame and per tick, and that it was tried with
  low-end mode on.
- **Measure, don't guess.** spark is in the pack: `/sparkc profiler start`, play a minute, `/sparkc profiler stop`
  (client); the same with `/spark` on the server. Profile before and after a change that could cost frames, and name the
  profile in the PR. Andy's profiles found plant meshing at 18%, then 12%, of every frame (`client/FoliagePreset`).
- **Where this pack loses frames:** particles, entities, block entities, translucent layers and memory (Interactive
  Foliage was removed from the pack for now after still taking ~10% of every frame on Low).
- **Low-end mode** (`client/LowEndMode`) turns off what's extra: shaders, far terrain, plant bending, sky extras.
  New client-only extras check it and switch off or thin out (`LowEndMode.on()`; Kingdoms reaches it by reflection,
  `CloudDecks.lowEnd()`). Kitchen ships alone as Vanilla+, where Powers isn't there, so its heavy effects carry their
  own cap instead (as `RagdollBudget` does with `GoreRules#RAGDOLL_CAP_RULE`).
- **Particles:** set a most-per-second for each effect, fewer in low-end mode; fewer larger particles for anything
  long-lived. Effects go through `MagicFx` / `Fx` / `ClashFx`.
- **Entities and block entities:** fewer cubes and bones in models; static things are baked block models, not block
  entity renderers (a renderer draws every frame for each block in view). Anything that simulates bodies or debris has
  a cap and settles its oldest first.
- **Overdraw:** prefer cutout to translucent render types; stacked translucent layers (glass, water, ghostly mobs,
  fog sheets) cost the most where they overlap.
- **Server ticks:** don't scan the world or every entity each tick; run checks every few ticks, spread over players or
  chunks, and stop when nobody is near. Never block the server thread waiting on chunks.
- **Memory:** a static map keyed by player or entity is pruned on logout, death or unload; never let it grow for the
  whole session.
- **Shader warm-up** for our own effects belongs to `client/Warmup` on the title screen, not the first frame they show.
