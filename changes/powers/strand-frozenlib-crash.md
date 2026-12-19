# The server starts again with the Strand in (FrozenLib crash on load)
- **Fix**: the dedicated server stopped while loading datapacks ("Failed to load datapacks", `AssertionError` in
  FrozenLib's `StructureSetAndPlacementInterface.frozenLib$addGenerationConditions`). FrozenLib (in the pack for Luna
  Slimes) injects that interface into every `StructurePlacement` but gives real methods only to
  `AbstractSpreadingStructurePlacement`; the Strand's own placement (`FutureStrand.Starts`, from #3857) implements
  `StructurePlacement` directly, so FrozenLib's throwing defaults ran. `Starts` now has the three methods itself
  (matched by name, FrozenLib isn't on our compile path) and honours any generation conditions FrozenLib hands it.
- Built; descriptors checked with javap against FrozenLib 3.0.3. Not booted with the full pack here.
