# Roaming bands no longer get stuck at shared fires
- **Bands roam again**: friendly bands resting in the same town kept extending each other's stay, so a busy town never let
  them go (on the Deck server, 14 of 35 bands sat on one block all day). By day a band now stops at a fire only when it's
  travelling, has been on the road for 2 minutes, and isn't all but where it's going. At dusk they still stop for the night.
- **Arriving counts**: a band reaching a town where others rest goes on in and does its business there (hunters sell their
  game) instead of stopping at a fire just short of it.
- **The count is honest**: the daily `[board]` line's "fires shared" (and the noted meetings) only counts a fire that a
  band stopped for.
- `Bands.wouldStop`, `Bands.shareFire`, `Meetings.gather`.
