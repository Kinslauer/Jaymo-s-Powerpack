# Finite water steps aside for Flowing Fluids, trash slot beside the helmet
- Kitchen's finite water and rain refill (`FiniteWaterMixin`, `RainRefillMixin`) moved to their own mixin config, `jaymoskitchen.water.mixins.json`, whose plugin `climate/FiniteWaterMixins` skips them when Flowing Fluids is installed. `FiniteWater.enabled()` says which is in charge.
- With Trash Slot installed, its slot in the player inventory starts on the left edge beside the helmet, where the empty bauble box sat (`client/compat/TrashSlotSpot`, `TrashSlotLayouts`; the player can still drag it). Other screens keep Trash Slot's own spots.
- Built only; not played.
