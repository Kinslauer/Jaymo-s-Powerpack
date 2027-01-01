# Living Armor no longer fills your view in first person
- **Living Armor in first person** (with First-person Model on): the suit's chest, shoulders and back tendrils aren't drawn
  round your eyes any more. Look down and you still see its waist, its legs and its arms from the elbow. Andy, trying the black
  suit: "the first person view is extremely cluttered... I cannot see anything but the symbiote inside it".
- Every Living Armor body is cut at the height your own body already was (`FirstPersonTrim`), the strands crawling over it
  too. The chest emblem isn't drawn in your own view. While you hold something the game's own way, the suit's arms aren't
  drawn a second time.
- Nobody else sees a change: third person, other players, and lying on your back are as before. Below 60 bond the mask still
  comes over your eyes, as it was meant to, but without the chest.
- `SymbioteBbModel.Without`, `SymbioteSuitRenderer`, `SymbioteExtraVisuals`, `FirstPersonTrim.trims`.
- Not played.
