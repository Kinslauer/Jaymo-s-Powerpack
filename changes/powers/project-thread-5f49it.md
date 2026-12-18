# Boxing gear worn one piece to a hand: strap on, Hands place, snug glove look
- **One per hand** (Andy: "the bracers should look like a glove overhand like the hidden blade and you should need two
  of them, one per hand"; his picks covered all of boxing's gear). Hand Wrap, the cestus and the bracers are each one
  hand's now (singular names); make two for a pair. The two may differ.
- **Strap on / off**: use a piece to strap it on that hand's wrist (the other wrist if that one wears something), or
  put it in the Hands place, which shows the main wrist's piece and a 2 when both wrists wear something. Sneak + use
  with that hand empty, aiming at nothing, takes it off into the hand. A Kingdoms hidden blade may be on the other wrist.
- **Fighting**: the main wrist's piece is the left click's weapon with that hand empty, the off wrist's punches on a
  right click at a foe; each wrist gives its own arm its armour; one piece alone blocks halfway between bare fists and a
  pair (block cost). Held, a piece is only an item (no damage, boxing or guard). The Darktide's conjured tide fists are
  held as before.
- **NPCs** with fist gear in the main hand get a second in the off hand, so they wear a pair.
- **Look**: a snug glove over the hand, a cestus's studs on it, a bracer's cuff round the forearm the hidden blade's
  size; drawn only on the arm that wears it, first and third person. New worn textures (tools/gauntlet_assets.py).
- Classes: `boxing/Wrists` (new, attachment `jaymospowers:wrists`), `boxing/FistGearItem` (new), `baubles/HandPlace`,
  `boxing/BoxingGear`, `boxing/Boxing`, `boxing/OffhandPunch`, `combat/Guard`, `combat/GuardKey`,
  `baubles/BaublesMenu`, `mixin/HeldFistGearLivingMixin` (new), `mixin/WornFistsLivingMixin`,
  `client/armory/FangGauntletsClient`, `client/mixin/WristTakeOffMixin` and `HandPlaceCountMixin` (new).
- Built; not played.
