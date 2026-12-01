# Loot any body the same way; burnt bodies go flat instead of small
- **Loot**: sneak + a tap of use, or a double tap, opens a body's loot screen every time, with arrows still in it and whatever is in hand (it still hands over a fish's or a machine's things at once). One tap still pulls an arrow, or loots once they're out; a hold still drags and sneak + hold still lifts. Two quick taps no longer read as a hold. Not on an animal's carcass, a body small enough to pocket, or one on fire or burnt out. `LootGesture`, `CorpseEntity.lootGesture`.
- A click with something in hand opens the loot screen too; it used to spill the pockets on the ground or take the gear a piece at a time.
- **Burnt bodies** flatten to 35% of their height and keep their length and width, instead of shrinking to 45% all over. One held, dragged, hung, pinned or in a cart isn't flattened. `CorpseRenderer`.
- Built; not played.
