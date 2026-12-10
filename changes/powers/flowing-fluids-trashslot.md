# Flowing Fluids and Trash Slot in the pack
- **Flowing Fluids** (Traben, LGPL-3.0, 26.3 2.0.3) joins the pack: water settles by level and runs downhill, rivers and lakes included. It runs the rivers too (Andy's pick: we test it and go back if things break).
- Set up once by `core/FlowingFluidsPreset` (pre-launch): no world-gen plug pass (lakes find their own level), leveled waterlogging off (launch setting 0, forced every launch so client and server match), farmland and animal breeding don't drain water, auto performance on with no chat messages, no start message. Buckets and bottles take real water; seas, rivers and swamps keep refilling (its defaults).
- Water only moves within 64 blocks of a player: `compat/FlowingFluidsCompat` puts the reach back to 64 whenever auto performance widens it.
- Tide-held water (`SeaTides.held`) is left alone by Flowing Fluids' refill/dry random ticks too (`SeaTidesRandomTickMixin`, applied after theirs); `SeaTidesFluidMixin` now runs before its flow cancel (priority 900).
- **Trash Slot** (Twelve Iterations, modpacks allowed) joins the pack. The Powers tab on the inventory's left edge moves down 33 px when Trash Slot is installed, below the trash slot.
- Built only; not played. Not checked: a boot with Flowing Fluids and Kingdoms' Tsunamis/Dynamic Waters rivers together, how lakes settle with the plug pass off.
