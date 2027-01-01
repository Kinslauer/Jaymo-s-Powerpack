# Mohknee's pink moss hills, and its trees bare in winter

- **Pink moss.** A low mat of creeping phlox, new to the pack, that covers whole hillsides on Mohknee: patches 12 to 24 blocks across, laid over open grass only where the ground rises and falls 4 blocks or more (about one chunk in five). It flowers pink in spring and is green the rest of the year, changing a few at a time. It is always in flower in a world with no seasons.
  - Walk on it like a carpet. Break it with anything (a hoe is fastest) and it drops itself. Set down, it takes the season's look.
  - It's only laid on land made from now on. Land already made keeps what it had.
- **Bare trees.** In winter, on Mohknee, the cherry, oak, birch, maple and ginkgo shed every leaf, a few at a time, and stand as bare black boughs until spring, when they leaf again the same way. The firs keep theirs.
  - Only a tree's own leaves shed. Leaves a player put down, and trees off Mohknee, stay as they are.
  - Bare boughs let the sun through, keep the tree's shape and still decay as leaves do when the trunk is cut. Broken, they sometimes drop a stick.
- Classes: `PinkMoss` (new, with its worldgen `PinkMoss.Slopes`), `WinterBoughs` (new), `WinterBoughsMixin` (new: a tree's own cherry, oak and birch leaves now tick now and then), `BlossomWilds` (`TurningLeaves` sheds too).
- Art: our own, drawn for this (pink and green moss, black twigs).
- Cost: leaves that shed tick at the game's random tick rate, and do nothing but a quick check off Mohknee or out of winter. Every cherry, oak, birch, maple and ginkgo block on Mohknee changes once at the start of winter and once at the start of spring, spread over a few minutes. Not measured.
- Not tested: not seen in the game. Frame and tick cost weren't measured, and it wasn't tried in low-end mode or on the Deck.
