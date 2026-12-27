# deep space - worlds that hold still, no end to it, breath and burnt clothes
- **The worlds in deep space no longer flicker.** Every piece of the sky there (and of the high sky, and of a falling world) was
  drawn twice in the same place, lit differently each time; now once, facing you. Each world also has a layer of its own, nearest
  first, so none cuts into another as you see it (`HighSkyClient`, `FallingWorldClient`).
- **No two worlds touch.** Several passed right through each other on their ways round the sun. They now hang at heights of their
  own and the Pale Moon keeps closer to home, so there are always at least 60 blocks between any two (`SpaceFlight.HEIGHT`,
  `Solar.MOON_DISTANCE`; the tides are as they were). A falling world comes in over or under the others (`Incursion`).
- **Deep space has no end.** The push back at its floor and roof is gone, for flyers and pods, and being far down no longer hurts
  or loses anything but a stray shot (`DeepSpaceNoFloorMixin`). Sideways it ends only where every Minecraft world does, 30
  million blocks out.
- **The Solmeri, and anyone attuned to ki, breathe anywhere**: in deep space, the thin high sky and on the worlds with no air
  (`SpaceFlight.needsNoAir`). A Z Fighter who isn't attuned still breathes on ki.
- **Coming down out of space does nothing to the Solmeri.** Their clothes, costume and armour char instead, and at sonic speed
  in air too: singed, charred, then burnt black after about a hundred seconds of it. It never marks bare skin, netherite doesn't
  char (`Charred`, `CharTextures`).
- **Burnt clothes stay burnt till they're mended**, MCA outfits too: a tailor mends them or sells you new ones (Kingdoms), or
  they're new when you respawn. Only armour washes clean, in water or by scrubbing, not in rain. A costume over your clothes burns
  in their place, keeps it when it's taken off, and is mended by a tailor or at the Costume Table as tears are
  (`CostumeDesign.burnt`). You're told as they get singed, charred and burnt black.
- `/unlockall` says it attunes you to ki, which it always did.
- Built, game tests pass (`SpaceRoomTests` runs the worlds round for years); not played.
