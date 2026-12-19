# Still corpses rest easy on the server

- A body lying still in calm water now floats asleep instead of being nudged awake every tick, so a lake full of corpses no longer costs the server time.
- Sleeping bodies in still water check the water round them once a second instead of every tick; a body in a current, or one that's knocked, reacts at once as before.
- `RigidParts`/`RagdollBody`: a body in water that no current or lava moves counts as settled (`afloat`), so it can sleep; `CorpseEntity.updateFluidInteraction` re-reads the fluid every 20 ticks while asleep and unpushed.
- Built; not played.
