# The trash tab matches the powers tab and takes a drop anywhere on it, and the Maw is city
- **Trash tab**: Trash Slot's slot on the inventory's left edge is now drawn as one of our tabs, the same size and shape as the powers tab and in one column with it (`EdgeTab`, `trashslot.mixin.TrashTabMixin`). With something in hand, anywhere on the tab takes it, and the tab lights up where it does (`TrashReach`).
- **Why it was hard to hit**: Trinkets' hidden slot group beside the helmet answered "not this slot" before our own check ran. The whole check is wrapped now, so ours comes first (`WornSlotHoverMixin`).
- **The Maw**: city nearly everywhere (an eighth of it was bare), more buildings to a district, more towns, and few quarries and solar farms (`MawCities`, the `maw` world style). Only newly made ground changes: Maw chunks already visited stay as they are.
- Built; not played.
