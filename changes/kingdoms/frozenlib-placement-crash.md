# The server starts again with the new castles in (FrozenLib crash on load)
- **Fix**: the dedicated server stopped while loading datapacks (`AssertionError` in FrozenLib's
  `StructureSetAndPlacementInterface.frozenLib$addGenerationConditions`). FrozenLib (in the pack for Luna Slimes) calls
  that on every structure set's placement, and a placement class that implements `StructurePlacement` directly has to
  bring its own. Kingdoms' five now do: `Lone`, `CaveHollow.Middle`, and `MapBuilds`' `Quarter`, `KeptTo` and `Fixed`.
  Where the builds stand hasn't changed. Same crash as the Strand's in Powers (#3875).
- Compiled; method names and descriptors checked with javap against the FrozenLib in the pack. Not booted with the
  full pack.
