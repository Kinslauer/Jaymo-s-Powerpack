# The tinkered dagger is the tinkered knife
- **One blade, not two** (Andy's Five mods pick, 2026-12-09): the tinkered knife (PR #1204) is gone. It had the same parts as the dagger (small blade + tool handle), so the Tool Station always built a dagger, and it had no model, so it drew as the missing texture. The dagger now does the knife's job.
- **Metal mark on daggers**: a dagger whose blade is cobalt, slimesteel, manyullyn, queen's slime or hepatizon marks what it hits 1 time in 10 (poison, slowness, weakness, fire, wither), from `TraitEffects` (now `ToolType.DAGGER`). Trait tooltips say "dagger".
- **Old knives**: a `jaymospowers:tinker_knife` read from a save is looked up as `tinker_dagger` (`OldTinkerKnifeMixin`), keeping its materials.
- Cobalt, manyullyn, queen's slime and hepatizon still have no tool-part art, so tools in them draw as the missing texture until the art agent's task lands.
- Built; not played.
