# Peterwolf's Forest Fire leaves the pack
- **Gone**: Peterwolf's Forest Fire & Firefighting (our 26.3 port in `ports/forestfire`) is out of the pack. Andy: none
  of it was used, and it got in the way of the title screen (the port had its own `TitleScreenMixin`). Fire is
  vanilla fire again, with nothing else on top.
- Its preset (`core/ForestFirePreset`) is gone from the preLaunch entrypoints. The pack tasks no longer build or ship
  its jar, and `profileMods` moves an old copy out of the CurseForge profile (mod id `peterwolfs_forestfire` in
  `removedIdsFromProfile`). The Deck's server swaps its mods folder whole, so it drops the jar on the next deploy.
- A world that had its pumps, hoses or gear will lose those blocks and items.
- Built; not played.
