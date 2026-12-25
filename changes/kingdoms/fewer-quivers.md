# Fewer skeletons wear quivers; those that do never run out of arrows
- Andy (12-25): "less skeletons should spawn with quivers, those that do have unlimited arrows, all else keep up to 16 or whatever they pick up". Goes for skeletons, strays, bogged and parched.
- **Quivers**: 1 bow skeleton in 4 wears one (`MobAmmo.QUIVER_ONE_IN`, was all of them), picked as it spawns and kept; one with no bow never does. Existing skeletons are picked as they load.
- **With one**: it never runs out until the quiver is broken off its back or emptied by a player who has it down. What it shoots can't be picked up, so it isn't an arrow farm.
- **Without**: it starts with 8 to 16 arrows (was 6 to 12), and takes every arrow it finds when short, whole stacks too. Out of arrows it still fights with what's in its hands and goes looking for more.
- Only a skeleton wearing a quiver drops one, and only its back can be hit there.
- Built; not played. Classes: MobAmmo, QuiverLayer; game tests: SkeletonArrowsTests.
