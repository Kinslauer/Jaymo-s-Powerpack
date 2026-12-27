# trees' leaves know how far their trunk is from the start
- Every leaf of a tree the game grows (moon, Aether, banyan, oak in some features, saplings too) came into the world marked as far from any wood. Quick Leaf Decay only counts leaves of one kind while a single leaf is being updated, and a whole new tree is measured without one, so it counted none. That's the cause that wasn't found on 2026-12-18.
- Each of those leaves then found its true distance by ticking when its land loaded: **9 to 14% of the server's time** flying over saved land on a test server. They're now right when the tree is grown (`TreeLeafDistanceMixin`), and fewer should drop saplings and sticks under trees that still stand.
- New land and new saplings only: trees already in a world still settle the old way, once.
- Game test `TreeLeafDistanceTests`. Reason only. Built; not played.
