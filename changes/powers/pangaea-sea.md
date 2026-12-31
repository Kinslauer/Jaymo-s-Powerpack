# the tide climbs higher every day under a falling world
Andy's Pangaea picks, 2026-12-31, while a world falls on the Overworld.
- **The sea moves by itself** for as long as one is falling, whatever `/tides` is set to, within 48 blocks of a player on natural shores. High water comes a block and a half up the shore on the first day, then two, two and a half, and three on the last; each low water drops as far. The hours are the tide table's own. Pushed away or broken, every shore goes back to how the world made it.
- **The sea can draw back**: four blocks down, twenty blocks out, over about ten seconds, and in again. Kingdoms does it before each wave of the last day.
- At most 192 blocks change a tick while it moves; `/tides lag` still measures it. `/tides draw` (operators) draws it back while a world is falling.
- When the lands join, every shore is put back first, so none of the old sea is left in the new land.
- `water.SeaTides#pulled`, `#climb`, `#drawBack`.
- Built; not played.
