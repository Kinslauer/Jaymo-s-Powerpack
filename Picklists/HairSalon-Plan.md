# Hair growth and the tailor's salon: plan

Andy (2026-12-02) linked **Immersive Hair Growth** (Mellowitsch, CurseForge 1810536): "Our MCA models have a hair
customization, but nothing like this, can we implement it? tailors might be able to have a salon as well". It is
**All Rights Reserved** with no source, so nothing is copied: our own build on MCA's layered hair. Pick list:
https://claude.ai/artifact/MACQU6JcduyxfxNxsaShuL (db doc `picks/andy`). He ticked all 19 rows, no notes (so B3 as
written: the comb styles only within your length; C4 natural dyes only).

## What MCA already gives us

- Hair in five layers (`LayeredHair.Category`: base, bangs, back, front, extra), kept in MCA data
  (`HairBase`/`HairBangs`/`HairBack`/`HairFront`/`HairExtra`) on villagers and on a player's MCA look
  (`PlayerSaveData`), synced to everyone. Back is hair down the back of the body (3 to 12 of the body's 12 rows),
  front is locks over the chest, extra holds buns and tails. MCA's hair layer hides the legs, so the hip is the longest.
- `VillagerLike.setHairDye/clearHairDye` (OldAge already greys elders through it, leaving dyed hair alone).
- MCA's comb (craftable; also a Powers tool build) opens MCA's hair editor on yourself. Edits come back through
  `VillagerEditorSyncRequest.handleServer`.
- Kingdoms `Hair` already makes a lock of hair (scrying) with shears or a brush on someone held, bound, downed or asleep.

## How growth works

Everyone carries a length (0 cropped, 1 short, 2 collar, 3 shoulder, 4 mid-back, 5 long) and the style they last
chose at full length. The shown back and front layers are that style cut to the length: we ship pre-cut copies of
MCA's back and front textures (`tools/gen_hair_cuts.py`, ragged last row) at 3, 6 and 9 rows (back) and 4 and 7
(front), and the server swaps them in. Growing never invents a style; cutting picks one.

## Parts (one PR each)

1. **Growing hair and the salon** (A1, A4, A5, B1, B2, B3, B5, C1, C4): `HairGrowth` (length + chosen style on
   villagers and players, a stage every few days, config), pre-cut textures, scissors item (B1; locks of hair),
   hair tie (B2; MCA extra layer), MCA's comb held to your length (B3), Hair tab in the H menu (B5), Haircut button at
   the tailor (C1, built like the wardrobe fitting), natural dyes at the salon that fade (C4), rough starts begin
   shaggy and captives grow out (A4), the undead/hollows/bald-born don't grow (A5).
2. **New hair art and beards** (A2, A3, D1): our own waist-length back styles, long front locks, a long braid (added
   to MCA's hair layer lists by data); a beard layer (stubble, short, full) drawn over MCA's face in the hair colour,
   synced; culture and calling styles for new villagers and Heritage starts.
3. **The salon's life** (B4, C2, C3, C5, C6, D2, D3): styling a willing friend, family member or player (accept
   card), the barber's chair with the tailor working round you, villagers going for haircuts by personality, your
   locks in the tailor's bin for a day, wigs from cut hair, people noticing, mourning cuts and monks' vows.
