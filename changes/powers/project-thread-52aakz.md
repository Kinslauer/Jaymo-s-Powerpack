# Grab live fish with right-click or the interact key
- **Right-click a live fish** with a bare hand and it's taken by the tail into your right hand, as F + a tap does (`Carry.grabFish(player, fish)`). A bucket, net or rod in hand keeps right-click for itself.
- **Right-click at the water** (or the riverbed under it) with a live fish in front but not right under the crosshair grabs the one aimed at or the nearest in front (`LiveFish.Grab`, `CarryUseMixin`). Doors, chests, levers, dry ground and Shift + right-click keep their own click.
- **Interact key (X)** says "Grab" on a live fish while your hand is bare and takes it (`InteractShare`).
- F + a tap still grabs. Vanilla+ (Kitchen's own fishing) unchanged.
- Built; gametests pass (`FishTests`, 3 new); not played.
