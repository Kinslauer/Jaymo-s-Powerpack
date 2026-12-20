# A village signpost no longer freezes the server
- **Signpost's village signposts no longer hold up the server while new land is made.** Each one looked for the nearest village out to a huge distance, making land on the way, while the whole server waited: 3 s and 12 s on the Deck (2026-12-20). It now looks only within two village spots of the post and skips any spot whose land isn't made yet, without making it. A post stands in its own village, which is already made, so it still gets that village's name.
- Classes: `mixin/signpost/VillageSignpostScoutMixin` (Signpost's `VillageGenUtils` search, through `Scout`).
- Built; not played.
