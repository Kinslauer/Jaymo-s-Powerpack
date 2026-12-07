# An MCA villager in Immersive Armors no longer crashes the server
- **Server crash (Deck, 2026-12-06 6:52 PM)**: MCA ticks a villager's own inventory without saying which body slot an
  item is in, and that inventory holds the armour the villager wears. Immersive Armors saw the piece was worn and read
  the missing slot, which crashed the server ("Ticking entity", `ExtendedArmorItem.equipmentTick`). Kingdoms dresses its
  MCA guards and raiders in Immersive Armors sets, so any of them could do it. A piece ticked without a slot while it is
  worn is now ticked as worn in its own slot (`EquipmentTickSlotMixin`), so its set's effects keep working on villagers.
- Only with Immersive Armors in the pack. Built; not reproduced in game.
