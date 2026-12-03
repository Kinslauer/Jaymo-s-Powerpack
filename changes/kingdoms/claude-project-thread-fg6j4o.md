# NPC anglers fish only in a real body of water
- **Real water only**: town fishers, fishermen at their barrels, any NPC casting from the bank and MCA's fishing chore now only fish water a fish could live in: at least 24 joined blocks across the top (a 5x5 pond) and 2 deep somewhere. A farm's water hole, a puddle, a fountain or a one-deep ditch no longer gets a line in it; with only those near, they don't fish. Ship crews casting off the rail are at sea and skip it.
- New `OpenWater.fishable` (flood across the top, cached per tick); used by `TownWork.fish`, `Jobs.water`, `Anglers.cast` and `McaFishingMixin` (MCA `FishingTask` water filter).
- Built; not played.
