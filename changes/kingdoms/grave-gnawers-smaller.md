# Grave-gnawers: smaller packs, weaker, half size
- **Half size**: grave-gnawers are drawn at half their model's size, with half their old bodies (0.4 x 0.7 blocks, was
  0.8 x 1.4) and a halved shadow. The spined pack leader is three quarters of his old size (0.75 x 1.5, was 1.0 x 2.0),
  so he stands out over his smaller pack (`CorpseEaters`, `CorpseEatersClient.GNAWER_SCALE`, `LEADER_SCALE`).
- **Weaker**: a gnawer has 12 health (was 18), bites for 3 (was 4) and has no armour (was 2); the leader has 24 health
  (was 36), bites for 4 (was 6), armour 3 (was 5) and knockback resistance 0.2 (was 0.4) (`GraveGnawer`). Knitting back
  is unchanged (twice at most, to 60% of the new, lower health).
- **Smaller packs**: out at night they come in ones and twos (were two to four); a pack drawn by the dead left lying is
  two or three (was two to four, the leader counted among them when he comes), and no new pack comes while four
  gnawers are within 64 blocks (was six). Nests still breed one at a time, as before.
- Gnawers already in a world are smaller at once, but keep the health they were saved with until they despawn.
- Built by CI; not played.
