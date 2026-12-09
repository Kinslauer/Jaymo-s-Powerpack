# Symbiote Models & Extra Visuals Port Plan

Source: `Picklists/Symbiote models and extra visuals pick-list.md` (42 of 45 rows ticked by Andy on 2026-12-04; unticked: `su-rose`, `su-virelle`, `su-faesaral-beast`).
Licence: **Port with author permission** — Sev Champion / AiroSheanX64 (`Symbiotes Unleashed`, `Symbiote Biomass Library`, `Custom Symbiotes Assets`) and Airo (`Symbiotes Unleashed: Extra Visuals`). Keep credits in `licenses/symbiotes-unleashed/CREDITS.txt` and change notes.

Andy's answers:
- `su-mapping = map-strains`: Assign chosen models to Black, White, and Red (replacing/upgrading `WebHulk` / `WebSlender` / thin armor), while keeping every ported model selectable/modifiable via a clean data-driven registry so we can tune and modify them for our symbiotes.
- `su-extra-blend = blend-upgrade`: Layer Extra Visuals alongside our existing tendrils, and upgrade `WebSuitWrapLayer` with `BodyCrawlMesh`.

Source JAR paths (on local machine):
- `SymbiotesUnleashed-1.20.1-0.1.780.7.jar`
- `SymbiotesExtraVisuals-1.20.1-0.2.0.jar`
- `symbiotescustom_assets-forge-1.20.1-0.4.7.jar`
- `SymbiotesUnleashedAssets-1.20.1-1.5.14.jar` (downloaded to conversation scratch)

## Patch 1: Foundation — 26.3 `.bbmodel` Suit Renderer, Extra Visuals, Blocky Tendrils & Core Strain Models
Rows: `su-bbmodel-renderer`, `su-transform-stages`, `su-edge-tendrils`, `su-blocky-tendrils`, `ev-body-crawl`, `ev-micro-tendrils`, `ev-ground-entangle`, `ev-growth-bridge`, `su-guardian`, `su-predator`, `su-ravok`, `su-agent`, `su-negative`, `su-all-black`, `su-praetyr`.
- Port runtime `.bbmodel` parser, bone-to-player-limb binding, keyframe animator, host visibility handoff, and first-person arm renderer to Fabric 26.3 (`RenderLayer` / `SubmitNodeCollector`, Iris-safe, `BodyCover` integrated) under `client/power/web/model/`.
- Wire strain default models (`BLACK` -> Guardian / Venom big body + All-Black/Agent thin option, `RED` -> Predator / Carnage body + Praetyr bloom head option, `WHITE` -> Ravok / Anti-Venom + Negative thin body) and add a model/style override selector in `WebSymbioteSettingsScreen` so Andy can test and compare every ported model in-game.
- Port progressive transformation reveal textures (`WebSuitGrowth` / `WebSuitTear` driving stage index) and `TransformationEdgeTendrils`.
- Port all four `SymbiotesExtraVisuals` systems (`BodyCrawlMesh` upgrading `WebSuitWrapLayer`, `MicroTentacleMesh` with adapted `micro_tendril_*.png` textures, `GroundEntanglementLayer`/`Mesh`, `GuardianGrowthBridge` bound to `WebSuitGrowth`).
- Port `dev.hestia.blockytendrils` (`BlockyShape`, `SegmentSurface`, `MassTendrilSurface`) wired into `WebTendrilLayer` / `WebSymbioteSettingsScreen`.
- Add credits in `licenses/symbiotes-unleashed/CREDITS.txt`.

## Patch 2: Full Symbiote Model Library (all remaining 25+ ticked suit bodies)
Rows: `su-biohazard`, `su-eclipse`, `su-netherrack`, `su-viridian`, `su-hybrid`, `su-voidborn`, `sc-beithir`, `su-cyanide`, `su-juggernaut`, `su-nyctus`, `su-reaper`, `su-vharaxis`, `sc-corpus`, `sc-febris`, `su-prince`, `su-vaelthorn`, `su-veyl`, `su-thalasel`, `su-royals-misc` (Maeve, Mirra, Nexus, Plasma), `su-golden-knight`, `su-negatives-misc` (Maul, Orryx, Vespera), `su-slim-suits` (Faesaral Small, Hyperion, Luxumbra).
- Extract and register every ticked `.bbmodel`, its base/emissive/adapted textures, and progressive transform reveal stages (optimised cleanly to avoid bloating the JAR unnecessarily while preserving full visual fidelity).
- Register every model in `SymbioteModelRegistry` with proper bone mapping, scale, first-person arm mapping, and animation mappings (`Idle`, `Walk`, `Run`, `Bite`, `Attack`, `Transform`, `Roar`, etc.).

## Patch 3: Weapons, Symbiote Pets, Xenophage Mob, Lab Props & Anti-Symbiote Nano Tech
Rows: `su-weapons`, `su-pets`, `su-xenophage`, `su-lab-props`, `su-nano-tech`.
- `su-weapons`: Port `spearblade`, `vaelthorn_tip_blade`, `vaelthorn_thorn_placement_guide`, `predator_weapons`, `luxumbra_lance_shot` + living-arsenal models into `WebMorphLayer` / `WebTendrilLayer`.
- `su-pets`: Port `symbiote_doggo`, `symbiote_cat`, `symbiote_parrot` as bonded pet symbiote overlays/forms (following `WebSymbioteSteed` pattern for tamed wolves, cats, parrots).
- `su-xenophage`: Convert `xenophage.bbmodel` to a GeckoLib 5.5.7 mob (`bbmodel_geckolib.py`, following `ReefDrakeRenderer`) with all 9 animations, symbiote-hunter AI, Black Reef / world spawn rules, and `(new)` `Lore.md` placement.
- `su-lab-props`: Port `incubator`, `glass_containment_center`, `glass_transfer_tunnel` as containment/display blocks for jarred symbiotes (`WebSymbioteJar`).
- `su-nano-tech`: Port `nano_suit`, `nano_suit_jetpack`, `nano_dragonfly_wings`, `nano_eye_module`, `nano_blade` as future-era anti-symbiote gear (hidden from medieval creative/JEI like TaCZ/Butterfingers, `(new)` `Lore.md` placement in Los Perrito future).

## 2026-12-09 update
Built: patches 1-3 all landed in PR #2780 (merged 2026-12-05): 51 bbmodels incl. every Patch 2 body, weapons, pets (SymbiotePetModels), Xenophage (GeckoLib), lab props, nano gear.
