# cheaper night sky and sun shadows
- **Stars**: the night check for which star you're looking at worked out where all 8,870 stars are, 20 times a second. It
  now passes over the ones too far north or south of your view on one stored number (`SkyClient#tick`, `SkyMath`). Drawing
  them asks whether the land hides a star only for the stars on your screen (`SkyClient#render`). The same stars show and
  are discovered.
- **Sun and moon shadows**: a block top's 64 squares each looked toward the light. Where only air and whole blocks are in
  the way, one look now does for the eight squares beside each other (`SunShade#shade`, `#walls`); leaves, slabs and fences
  are still looked at square by square. The shadows are the same.
- Both came from Andy's spark profile of 2026-12-28. Old and new sums compared outside the game on random cases; not played.
