---
status: stalled
task: symbiote-models-1
branch: symbiote-models-port
with: antigravity
pr: 
mods: powers
versions: 
started: 2026-12-04
owns:
  - src/client/java/com/jaymospowers/client/power/web/model/**
  - src/client/java/com/jaymospowers/client/power/web/WebSuitWrapLayer.java
  - src/client/java/com/jaymospowers/client/power/web/WebSymbioteLayer.java
  - src/client/java/com/jaymospowers/client/power/web/WebSymbioteHand.java
  - src/client/java/com/jaymospowers/client/power/web/WebHulk.java
  - src/client/java/com/jaymospowers/client/power/web/WebSlender.java
  - src/client/java/com/jaymospowers/client/power/web/WebSuitGrowth.java
  - src/client/java/com/jaymospowers/client/power/web/WebSymbioteSettingsScreen.java
  - src/client/java/com/jaymospowers/client/power/web/WebSymbioteSettingsClient.java
  - src/main/resources/assets/jaymospowers/symbiote_models/**
  - licenses/symbiotes-unleashed/**
---
# Symbiote models & Extra Visuals port (Patch 1)

**Task:** Port the Symbiotes Unleashed `.bbmodel` player-suit renderer, Extra Visuals (`BodyCrawlMesh`, `MicroTentacleMesh`, `GroundEntanglementLayer`, `GuardianGrowthBridge`), Blocky Tendrils, progressive transform stages, and core ticked symbiote models to Fabric 26.3 (`Jaymo's Powers`) with author permission.

## Plan
- Patch 1: 26.3 `.bbmodel` suit renderer + transform stages + edge tendrils + Extra Visuals + Blocky Tendrils + core strain models (Guardian, Predator, Ravok, Agent, Negative, All-Black, Praetyr).
- Patch 2: Remaining 25+ ticked symbiote models & textures.
- Patch 3: Weapons, pets, Xenophage GeckoLib mob, lab props, anti-symbiote nano gear.

## Notes
- Picks saved in `Picklists/Symbiote models and extra visuals pick-list.md` (42 of 45 rows).
- Credits: Sev Champion / AiroSheanX64 and Airo (author permission confirmed by Andy 2026-12-04).

## Done
Patch 1 committed on `symbiote-models-port` (`e1d70b204e`), Gradle build green, `tools/pr_checks.py` passed (200 files, 0 missing resources).
- Players see ported Blockbench symbiote bodies for Black (Guardian), Red (Predator, switching to Praetyr when blooming), and White (Ravok), plus Agent, Negative, All-Black, and Classic selectable in Symbiote Settings; 21-stage progressive pixel-reveal textures driven by `WebSuitGrowth`; Extra Visuals (body-crawl strands, arm micro-tendrils in 3rd & 1st person, transformation edge tendrils, ground entanglement tendrils); and toggleable Blocky Tendrils voxel shading.
- Not tested in a live game client yet. Ready for Patch 2 (remaining 25+ ticked suit bodies) or PR on Andy's word.
- 2026-12-04 09:37 No sign of work for 30 min: marked stalled (whoever ran it stopped).
