# corpses of Fresh Animations' mobs no longer fall apart
- **The bug** (Andy: "a few models are broken like the iron golem and wolf"): a dead wolf (or golem, or any mob Fresh Animations rebuilds) was ragdolled by vanilla's part names. On Fresh Animations' rig those are handles: the wolf's head, mane and tail hang off `body`, and the golem's `right_leg` carries both legs. So the corpse was drawn in twisted pieces.
- **Fix**: `PackRig` (asks Entity Model Features by reflection, once) tells a non-humanoid model a resource pack rebuilt. On one, the limb passes (`RagdollPose`, `Flop`, `Limp`, `RisePose`, `CrawlPose`) leave its parts alone. The body is still laid where its ragdoll lies (the corpse's pose stack). Fresh Animations draws the limbs, and Powers no longer pauses it for such a body.
- Player corpses, humanoid mobs and vanilla-shaped models ragdoll as before.
- Built; not played.
