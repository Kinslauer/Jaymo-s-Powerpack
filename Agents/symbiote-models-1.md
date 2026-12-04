---
status: running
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
Patches 1 & 2 committed on `symbiote-models-port`, Gradle build green, 36 of 36 symbiote suit models verified (0 missing assets).
- **Patch 1:** Runtime Fabric 26.3 `.bbmodel` suit renderer, Extra Visuals (`BodyCrawlMesh`, `MicroTentacleMesh`, `GroundEntanglementMesh`, `GrowthBridge`), `TransformationEdgeTendrils`, `BlockyTendrils`, 7 core models (`Guardian`, `Predator`, `Ravok`, `Praetyr`, `Agent`, `Negative`, `All-Black`), Symbiote Settings controls, and author credits.
- **Patch 2 & Emblem Support:** Ported all 29 remaining ticked symbiote suit bodies (36 total), stripped built-in chest/back emblems from 10 emblem-bearing models (`Agent`, `All-Black`, `Ravok`, `Negative`, `Eclipse`, `Plasma`, `Maul`, `Cyanide`, `Prince`, `Biohazard`) across base + transform stages + emissive layers, fixed `Biohazard` 128×128 UV resolution and `Voidborn` root visibility, and wired dynamic `SymbioteEmblem` chest/back rendering onto every ported `.bbmodel`.
- Ready for Patch 3 (`su-weapons`, `su-pets`, `su-xenophage`, `su-lab-props`, `su-nano-tech`) on Andy's "continue". Not tested in a live game client yet.
