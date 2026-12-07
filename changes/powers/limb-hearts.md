# limb health scaling hearts
- **Scaling limb hearts**: replaced percentage limb health display with a scaling heart system backed by Max Health (Heart Crystals, Hearty Meals) plus Kingdoms stats (`LimbHearts` reflection bridge, `Wounds.cap`, `Wounds.totalCap`, `HitRouting.spread`).
- **Body screen**: `Treatment.OpenBody` now sends each part's current health points and cap; `BodyScreen` draws vanilla heart rows per limb (tightening spacing or collapsing to a heart + count for very high caps) and shows `Hearts: X / Y` on hover. `WoundsHud` keeps its compact colored silhouette.
- Built (`compileJava`, `compileClientJava`, `processResources`); not played in-game.
