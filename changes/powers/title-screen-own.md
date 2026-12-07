# The title screen shows the pack's own panorama, then your last world's
- **Title screen**: Dynamic Waters no longer takes over the title screen's background or adds its "D" button there. Its river panorama is now the game's own, so a new install sees it, and once you've left a world Last World Panorama's picture of where you stood takes its place (its lock button still holds a picture you like). Andy's ruling of 2026-12-06 (docs/LookAndFeel-Plan.md, f2).
- An install that has already run Dynamic Waters keeps its old settings: switch "Custom Main Menu Panorama" / "Show Main Menu Button" off in Dynamic Waters' settings (or delete `config/dynamicwaters-common.toml`) to get the new title screen.
- Dynamic Waters' own settings screen shows the game's panorama now, like other screens, instead of always the river.
- Port changes (`ports/dynamicwaters`, its PORT.md): `PanoramaMixin` removed, the six river pictures moved to `assets/minecraft/textures/gui/title/background/`, both title settings default off.
- Built; not played. Unchecked: that Last World Panorama leaves the texture alone on a fresh install with no capture (its bytecode suggests so).
