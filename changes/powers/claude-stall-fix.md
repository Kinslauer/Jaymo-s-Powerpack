# The server no longer waits for land still being made (fishing ripples, gas vents, campfires)

- **Fishing ripples, gas vents**: they're looked for only in land that's ready. The game's own "is it loaded" is true of land still being made, and reading that held the whole server (seen on the Deck, 2026-11-30). `Flotsam`, `EdenCaves`.
- **Comfortable Campfires**: its look round each player every tick did the same; it's left out while any land in its reach isn't ready. New `CampfireLookMixin`.
- Built; not played.
