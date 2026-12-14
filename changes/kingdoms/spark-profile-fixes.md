# a lighter night sky and glow check, from Andy's spark profile
- **The night sky costs less to draw** (Andy's spark profile of 2026-12-14: its render was the heaviest of the pack's own code). It worked out every star's place from scratch each frame, all 8,870 of them, then again for each constellation line. Now the sidereal time is worked out once a frame, each star's declination sine and cosine once for the catalog, and the lines reuse the stars' places. The same stars in the same places, to the last bit.
- **Deepsense and Bloodscent cost less** with many creatures about. The game asks every creature it draws whether it glows, and each time we looked up your heritage, kit and skills. Now your side of it is worked out once a tick; what glows is the same.
- Classes: astronomy/SkyMath (directions, direction by index), astronomy/SkyClient, DeepSense (gates).
- Built by the PR checks only; not played.
