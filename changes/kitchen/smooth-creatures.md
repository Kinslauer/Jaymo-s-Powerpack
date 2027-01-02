# creatures go from one move into the next, and keep their feet where they set them
- **No jumps between moves**: a modded creature that strikes, is hurt or stops walking goes over from the pose it was in, in about
  three ticks. The new move starts at the same moment as before, so a blow looks the same by the time it lands. A move that has a
  blend of its own no longer goes by way of a stiff standing pose.
- **Walks match the ground covered**: a walk is played slower or faster, from half to 2.2 times, as the creature travels.
  A creature that sets its own walking speed keeps it.
- **Feet stay put**: while a foot is down it stays on its spot, and the next step makes up for it. Within 32 blocks, for 70 kinds.
  A leg made in one piece, like the bogre's, is lifted by what the edge of its sole would go into the ground as it leans.
- Dragons, actors in scenes, and bodies that are limp, getting up or catching their balance are left alone.
- **Smooth creatures: On / Off** in Video Settings turns all of it off (`config/jaymoskitchen-creatures.properties`). On by default.
- Only drawing: no hitbox, speed, damage or timing changed.
- `GeoFooting`, `GeoEase`, `GeoSteps`, `GeoPace`, `GeoLegs`, `GeoFootingSetting`, `GeoBlendMixin`, `GeoPaceMixin`,
  `GeoFootingVideoSettingsMixin`, `GeoLimpMobMixin`.
- Worked out and timed outside the game on the packs' own models and clips. Never run in the game: the button, the mixins and turning on the
  spot, slopes and stairs are untested.
