# torn stumps from Limb by Limb
- **Torn stumps** (ported from sh4de0's Limb by Limb, LGPL-3.0-only): a lost arm or leg on anything built like a person
  (`client/gore/torn/TornDraw`, `TornMesh`) now ends in a ragged, stepped tear in the body's own skin: skin torn along a
  wavy edge with flaps, flesh bulging in bundles, the bone sticking out with its marrow and a splinter, strands of sinew,
  lumps on the edge. Sleeves and trouser legs tear somewhere else than the skin. Every tear is its own (seeded by the
  body and the limb); a blade's cut is short and even instead, the bone cut through clean. A headless body gets a torn
  collar with the hole the spine left at its back (a clean chop leaves a level collar with the spine's cut end).
- Skeletons' bone cracks and splinters; golems, slimes, magma, snow, wood, spirits and sap tear the same ragged way in
  what they're made of (`TornKind`). With blood off the ragged shape stays in the skin's own colours, darker inside.
  Streamer safe, and the Kitchen's own gore switch, still draw bodies whole.
- **Vanilla+**: mobs that lost a part now show the stump (cut clean, since every part Severing takes is a blade's), and
  their corpses do too (`TornBodies`). The severed part flies off as the real head, arm or leg in its own skin, its end
  cut clean, and lies a minute (`Gibs#severed`, `Gib#LIMB`, `GibRenderer`), in place of the lump of flesh and bone shard.
- **Corpses** (both packs): a body's lost limbs show their stumps and its neck its collar, torn or cut as they were
  (`CorpseEntity#cleanCuts`, read from the new `jaymoskitchen.clean.<part>` tags beside the missing-part tags).
- How: the limb's box draws its torn stump in its place while the body's model is drawn (`TornCubeMixin`), so whatever
  the body is drawn with tears with it; a second pass of the same model in the torn ends' sheet
  (`textures/entity/gore/torn.png`) draws the insides. Meshes are built once per box, tear, variant, kind and blood
  setting and cached; drawing makes nothing new. A model that can't be read (not a person's, odd-sized boxes, Entity
  Model Features' rebuilt bodies, GeckoLib) is drawn as before. Jaymo's Powers reaches it through `TornBridge`.
- Licence: `LICENSE_limb_by_limb` (the LGPL and the GPL it builds on, and what was taken); each ported file names its
  source and what changed. Limb by Limb's name, mod id and icon aren't used.
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only. Not looked at in game:
  how the tears look on each mob, MCA villagers, ragdolled corpses (the bent limb's halves), Sodium/Iris.
