---
status: done
task: symbiote-models-1
branch: symbiote-models-port
with: antigravity
pr: 2780
mods: powers, kingdoms
versions: 
started: 2026-12-04
owns:
  - src/client/java/com/jaymospowers/client/power/web/model/**
  - src/client/java/com/jaymospowers/client/power/web/WebSuitWrapLayer.java
  - src/client/java/com/jaymospowers/client/power/web/WebSymbioteLayer.java
  - src/client/java/com/jaymospowers/client/power/web/WebSymbioteHand.java
  - src/client/java/com/jaymospowers/client/power/web/WebSymbioteClient.java
  - src/client/java/com/jaymospowers/client/power/web/WebMorphLayer.java
  - src/client/java/com/jaymospowers/client/power/web/WebBehemothClient.java
  - src/client/java/com/jaymospowers/client/power/web/XenophageRenderer.java
  - src/client/java/com/jaymospowers/client/power/web/WebSymbioteSettingsScreen.java
  - src/client/java/com/jaymospowers/client/power/web/WebSymbioteSettingsClient.java
  - src/main/java/com/jaymospowers/power/web/WebSymbiotePets.java
  - src/main/java/com/jaymospowers/power/web/WebSymbioteLab.java
  - src/main/java/com/jaymospowers/power/web/WebNanoGear.java
  - src/main/java/com/jaymospowers/power/web/Xenophage.java
  - src/main/resources/assets/jaymospowers/symbiote_models/**
  - licenses/symbiotes-unleashed/**
---
# Symbiote models & Extra Visuals port (Patches 1, 2 & 3)

**Task:** Port all 42 ticked items from Symbiotes Unleashed, Symbiote Biomass Library, Custom Symbiotes Assets, and Symbiotes Unleashed: Extra Visuals to Fabric 26.3 (`Jaymo's Powers`) with author permission.

## Done
All 3 patches committed on `symbiote-models-port`, Gradle build green, asset verification clean (0 missing), and `pr_checks.py` verified.
- **Patch 1 (`e1d70b204e`):** Runtime Fabric 26.3 `.bbmodel` suit renderer, Extra Visuals (`BodyCrawlMesh`, `MicroTentacleMesh`, `GroundEntanglementMesh`, `GrowthBridge`), `TransformationEdgeTendrils`, `BlockyTendrils`, 7 core models (`Guardian`, `Predator`, `Ravok`, `Praetyr`, `Agent`, `Negative`, `All-Black`), Symbiote Settings controls, and author credits.
- **Patch 2 (`fdbae5bcdb`):** Ported all 29 remaining ticked symbiote suit bodies (36 total), stripped built-in chest/back emblems from 10 emblem-bearing models across base + transform stages + emissive layers, fixed `Biohazard` 128×128 UV resolution and `Voidborn` root visibility, and wired dynamic `SymbioteEmblem` chest/back rendering onto every ported `.bbmodel`.
- **Patch 3:**
  - Made `Guardian` (Black), `Predator` / `Praetyr` (Red), `Ravok` (White), and any Settings-selected ported body render as the **intermediary Living Armor stage** (`armored && !bulked`) before stepping up to the towering procedural Big Suit (`WebHulk` / `WebSlender`).
  - **Symbiote weapon models (`SymbioteWeaponModels`, `WebMorphLayer`):** Ported `spearblade`, `vaelthorn_tip_blade`, `vaelthorn_lance_tip`, and `luxumbra_lance_shot` with strain-matched textures onto morphed weapon arms.
  - **Infested animal forms (`WebInhabit`, `SymbiotePetModels`, `WebHostBody`):** Removed pet-bonding (`WebSymbiotePets`); roaming symbiotes now infest Wolves, Cats, and Parrots directly, replacing the vanilla mob model with `symbiote_doggo`, `symbiote_cat`, or `symbiote_parrot`.
  - **Xenophage (`Xenophage`, `XenophageRenderer`, `ReefWorld`):** Converted to GeckoLib 5 (`xenophage.geo.json`, all 9 animations), spawning naturally on the Black Reef and hunting symbiote hosts with bonus bite damage and satiety drain. Added `(new)` lore entry in `Lore.md`.
  - **Lab containment props & Tinkerer's cave lab (`WebSymbioteLab`, `SymbioteLabRenderer`, `TinkererLabs`, `TinkererLab`):** Placeable `Symbiote Incubator`, `Symbiote Containment Tank`, and `Symbiote Transfer Cable` blocks storing and displaying jarred/canned symbiote samples; built into the Mad Tinkerer's Toxic Caves lab (Kingdoms `TinkererLab`) and sold in his lab wares (`TinkererLabs`).
  - **Anti-Symbiote Nano gear (`WebNanoGear`, `SymbioteNanoLayer`, `TaczHiddenJei`):** Five future-era toggleable Los Perrito modules (`nano_suit_core`, `nano_jetpack_module`, `nano_dragonfly_wings`, `nano_eye_module`, `nano_blade_module`) hidden from medieval creative tabs & JEI. Added `(new)` lore entry in `Lore.md`.
  - **Picklist applied & implemented (`SymbioteMutationResolver`, `WebHostBody`, `SymbioteSuitRenderer`, `TinkererOutfit`, `TinkererLab`):** Applied all 33 humanoid intermediary picks (`escalate` at <= 40% HP, power-gated so weak humanoids go straight to Big Suit, `hybrid` host/role/biome + strain pool, `player-adapt` by dimension/biome/Ascension, manual 36-variant picker removed, `Agent` White/Black only, `All-Black` Black/Red only). Added 5 distinct deterministic Mad Tinkerer clone outfits (sanguine coat + eye module, lab-white/gunmetal/cyan coat + eye module, full Containment Nano Harness, medieval knight/templar disguise, wizard robes for his long beard) and pre-stocked a live pulsing black symbiote sample in his Toxic Caves Containment Tank.
- Not tested in a live game client or server yet.
