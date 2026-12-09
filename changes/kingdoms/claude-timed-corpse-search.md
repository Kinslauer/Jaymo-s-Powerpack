# Body searches: Stealth and Thieves are faster and quieter, the dead's people come to look, downed and tied people searched the same way
- **Faster, quieter searchers**: each Stealth level takes 2.5% off a body search's time and noise (37.5% at 15), and a Thief's hands take 20% more (`BodySearch.pace`, given to Kitchen's `CorpseSearch`).
- **Who hears**: the rummaging is a noise monsters and guards hear (`Hearing.noise`, an action). Going through one of a realm's own dead where its law holds, up to 3 of its people within hearing come to look (`Senses.lure`), so they see the robbing as they do now.
- **Someone downed or tied** (the body menu's "Search them"): the same short bar, then their pockets turn up one at a time by rarity with the same sounds; the sidearm at their belt shows at once. Each player searches for themselves, kept until their pockets are rolled again. Getting hurt stops the bar and closes the screen. The screen is now Kingdoms' own (`PocketSearchMenu`, `PocketSearchScreen`), laid out as the two-row chest it was; putting things into a searched pocket still works.
- Not changed: the downed harness screen ("take their harness") stays instant.
- Built; not played.
