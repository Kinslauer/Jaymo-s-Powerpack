# skull crush - blunt blows cave skulls in, splintered and cracked
- **Crushed skulls** (Dege): a hard blunt blow to the head (a mace, a club or any blunt weapon from 4 health points,
  anything blunt from 8: a fist, a fall, an anvil) caves the skull in where it landed, with bone chips and a crack. The
  head is broken into cubes one skin pixel each: a ragged patch of skin is knocked out, a ring of bare, cracked bone
  shows round a smaller hole in the skull, and the inside shows through it, deeper the harder the blow. Cracks run out
  across the skin. A hat layer over the head is broken the same way. A helmet keeps most crushes off. Up to 3 on the
  living (they mend as the head heals), 6 on a corpse; corpses keep the ones they died with and a heavy blunt blow on
  one can cave its head in too.
- GeckoLib mobs (a Kingdoms Imp) crush too: the head bone's biggest cube, and a hat cube the same size over it, are
  drawn crushed in place of GeckoLib's own drawing, and the crater's inside is drawn on the head bone after. Their sides
  are the model's own (front minus z), not turned by a rest pose. Their other painted marks are unchanged.
- A head whose box isn't whole pixels is bent in instead, darker where it's deepest, with darker cracks. Nothing shows
  with blood off or streamer safe on. The killing blow that crushes a head off outright is unchanged.
- The cubes, layers and crater shape are ported from Player: voxel damage (MIT, licenses/LICENSE_player_voxel_damage).
  `core.wounds.WoundMarks` (CRUSHES, CORPSE_CRUSHES), `client.SkullCrush`, `client.SkullCrushGeo` (`SkullCrushGeoBoneMixin`), `client.Gouges`.
- Not built locally (this cloud can't reach the Fabric maven) and not played.
