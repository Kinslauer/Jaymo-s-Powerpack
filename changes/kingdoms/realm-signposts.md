# realm signposts - per-realm Signpost variants for roads, builds and inns
- **Signpost mod**: added Gollorum's Signpost 2.04.1 (Fabric 26.3, GPL-3.0-only) to the pack (`build.gradle`, `kingdoms/build.gradle` as optional `compileOnly`).
- **Per-realm sign variations** (`SignpostCompat`): each realm gets its own deterministic Signpost variation from a climate-matched pool (wood, stone and metal `ModelType`s, snow overlays in snowy lands, vine overlays in jungles and swamps, and contrast-matched ink) rather than every realm using the same default sign.
- **Roads, milestones and inns** (`Roads`, `Milestones`, `WaysideInns`): King's Road milestones place two-block realm-styled directional signposts pointing both ways along the road, and `Milestones` (coach/teleport menu and Road Charter charting) works on Signpost blocks as well as vanilla signs. Wayside inns use biome-styled large signposts.
- **New builds** (`Construction`): staked building sites place a realm-styled large signpost facing the seat, and pull it cleanly when construction finishes or is cancelled.
- Built (`kingdoms/build`); not played in-game.
