# conduit monuments keep to their own land
- Earth and Water's conduit monuments raised every pillar again for each chunk they touch, also far outside the land being
  made (1,565 log warnings in four days). Each chunk now raises only the pillars that start in it, and the brines are
  looked for only within reach (`ConduitMonumentReachMixin`). A brine spot too far away is left out, so a monument at the
  edge of a chunk may start with one fewer.
- Tested by `ConduitMonumentTests`. Not played.
