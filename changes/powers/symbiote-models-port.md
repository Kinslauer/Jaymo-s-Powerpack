# Symbiote Blockbench models and Extra Visuals (Patch 1)

Ported the Symbiotes Unleashed runtime Blockbench (`.bbmodel`) suit renderer, progressive transformation reveal stages, transformation edge tendrils, Blocky Tendrils surface shading, and Symbiotes Unleashed: Extra Visuals (body-crawl strands, arm micro-tendrils, ground entanglement tendrils, and transformation growth bridge) to Fabric 26.3, with author permission from Sev Champion / AiroSheanX64 and Airo (credits in `licenses/symbiotes-unleashed/CREDITS.txt`).

- **Strain body forms (`SymbioteBbModel`, `SymbioteModelSpec`, `SymbioteSuitRenderer`):** Black defaults to Guardian, Red defaults to Predator (switching to Praetyr's petal-bloom form when blooming), and White defaults to Ravok, with Agent, Negative, All-Black, and Classic selectable in Symbiote Settings (`WebSymbioteSettingsScreen` / `WebSymbioteSettingsClient`).
- **Progressive transforms & Extra Visuals (`SymbioteExtraVisuals`, `BlockyTendrils`, `WebSuitWrapLayer`, `WebSymbioteHand`):** 21-stage pixel-reveal textures driven by `WebSuitGrowth`, creeping frontier tendrils, idle and first-person body-crawl + arm micro-tendrils, ground entanglement tendrils when bracing or fighting a takeover, and toggleable voxel-shaded tendrils.
- Not tested in a live game client yet (compiled and checked via Gradle build and `pr_checks.py`).
