# Fix the Deck server crash when a villager drinks with an empty hand
- **Crash** (Deck server, 2026-12-17 7:37 PM ET, "Exception in server tick loop"): `WaterChores.drank` made drink drops from whatever the villager held in the errand's hand slot. When they wrung a wet cloth that slot was already empty, and 26.3 refuses to build an item particle from nothing ("Item must be non-empty"), which stopped the whole server.
- They still drink (sound, thirst gone); the drops only show when there's a cup in their hand.
- The same empty-item guard now sits on every other server effect here that shows crumbs or chips from a stack that can run out while it plays: guard meals, café dishes, camp suppers, handed food, whale cuts, spear pins.
- Built; not played. The Deck needs the new Kingdoms jar.
