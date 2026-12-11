# NPCs climb up to a foe standing at a ledge's edge
- **Chasing someone at an edge**: when you stand at the edge of a roof, stall or wall with your middle out over the drop, the guards and mobs after you no longer walk to the ground under you and wait there. They head for the block you're really standing on and climb up to it (`Footing.cell`, used by `EntityTrackerFootingMixin` for brain walk targets and `GroundPathFootingMixin` for chases).
- **Climbing from low ground**: dirt path, farmland, mud and soul sand sit a little under a full block, so a 2- or 3-block edge from them was just past an NPC's reach. The reach now has room for that (`NpcClimb.CLIMB_HEIGHT` 2.15, `CATCH_HEIGHT` 3.15).
- Built; not played.
