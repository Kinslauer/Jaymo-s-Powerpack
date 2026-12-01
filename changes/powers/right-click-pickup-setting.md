# right-click pickup can be switched off; shorter info on ground items
- **Options > Controls > Right-click pickup: On / Off** (on by default, each player's own). Off, right-clicking never
  picks up an item on the ground (Interactic Renewed), so the click goes to the block behind it or the item in hand,
  and walking over items picks them up again, for that player only (Interactic's item filter still applies). Its
  pickup key works either way. `PickupSettings`, `PickupChoice`, `PickupControlsMixin`, `InteracticConfigMixin`,
  `InteracticHelpersMixin`; saved in `config/jaymospowers-pickup.properties`.
- **Items on the ground** show their name and at most two lines under the crosshair, stopping before the attack and
  armour numbers. Inventory tooltips are unchanged. `GroundTooltip`, `GroundTooltipItemStackMixin`.
- Both sides need the update for walk-over pickup. Built; not played.
