# Peterwolf's Forest Fire leaves the pack
- **Gone**: Peterwolf's Forest Fire & Firefighting (our 26.3 port in `ports/forestfire`) is out of the pack. Andy: none
  of it was used, and it got in the way of the title screen (the port had its own `TitleScreenMixin`). Fire is
  vanilla fire again, with nothing else on top.
- Its preset (`core/ForestFirePreset`) is gone from the preLaunch entrypoints. The pack tasks no longer build or ship
  its jar, and `profileMods` moves an old copy out of the CurseForge profile (mod id `peterwolfs_forestfire` in
  `removedIdsFromProfile`). The Deck's server swaps its mods folder whole, so it drops the jar on the next deploy.
- **Title screen**: Forest Fire's long dedication along the bottom (over the world panorama) is gone with it. The yellow
  line by the logo (`ReasonSplashMixin`) still reads "what's yours" on the first title screen after the game starts;
  each title screen after that (back from a world) picks one of: "Avast ye", "'least i always have some pmeh to
  smoke", "Dedicated to all firefighters" (Forest Fire's dedication, shortened), "Dedicated to MOST white women",
  "Dedicated to the game", "Nick cannon got nayn on me", never the one just shown.
- A world that had its pumps, hoses or gear will lose those blocks and items.
- Built; not played.
