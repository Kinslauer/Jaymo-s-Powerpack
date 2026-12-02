# The villager statue is gone from world generation
- **No more villager statues**: Moog's Voyager Structures' villager statue has "village" in its name, so it was pooled with the towns and could win a village spot meant for a town (it took all seven spots near spawn on one test world). It no longer generates anywhere, in the pool or on its own spacing, and village spots go to towns again.
- `SharedPools.REMOVED` lists structures taken out of the world; `withoutRemoved` strips them from the world's structure placement before the pools are made. Moog's own files are untouched.
- Only land generated after the update: statues already built stay.
