# NPCs climb up to a foe standing at a ledge's edge
- Kitchen's freerunning copy (used without Powers) gets the same fix: chasers head for the block you stand on at a ledge's edge, not the ground under you (`Footing.cell`, `EntityTrackerFootingMixin`, `GroundPathFootingMixin`), and climbs from dirt path, farmland, mud and soul sand get a little more reach (`NpcClimb.CLIMB_HEIGHT` 2.15, `CATCH_HEIGHT` 3.15).
- Built; not played.
