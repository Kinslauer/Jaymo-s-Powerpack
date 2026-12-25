# Pre-generating a new world can't run the server out of memory
- **The server crashed 41 minutes into a new world** with its 6 GB full, while Chunky made the land ahead and nobody was on. Nothing held Chunky back however full the memory got.
- Pre-generation now pauses once the memory stays over 80% full for 10 seconds, and carries on by itself once it's back to 60%. The server log says when. It still gives way to players waiting on land, as before.
- `PregenPacing` (`HeapBrake`), with game tests for when it pauses. Not yet run on the Deck.
