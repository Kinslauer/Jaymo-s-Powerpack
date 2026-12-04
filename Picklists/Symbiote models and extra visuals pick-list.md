---
type: picklist
source: Symbiotes Unleashed + Custom Symbiotes Assets + Symbiotes Unleashed: Extra Visuals
url: https://www.curseforge.com/minecraft/mc-mods/symbiotes-unleashed · https://www.curseforge.com/minecraft/mc-mods/symbiotes-unleashed-extra-visuals
licence: Symbiotes Unleashed (Sev Champion) ARR with Andy's author permission to port · Custom Symbiotes Assets (Sev Champion) ARR with Andy's author permission to port · Symbiotes Extra Visuals (Airo) ARR with Andy's author permission to port · verdict: port and adapt
status: waiting-for-picks
created: 2026-12-04
tags: [inbox, picklist, symbiote, visuals]
---

# Symbiote models and extra visuals pick-list

Porting verdict up front: **all three JARs are Forge 1.20.1, so none drop into 26.3 Fabric as-is**, but with Andy's permission from Sev Champion and Airo we can port the `.bbmodel` models, textures, runtime Blockbench suit renderer, and Extra Visuals procedural meshes cleanly onto Fabric 26.3 (`RenderLayer` / `SubmitNodeCollector` and GeckoLib 5.5.7 where appropriate) and then adapt them for our **Black / White / Red** symbiotes.

One catch to keep in mind: the third JAR attached is **`symbiotescustom_assets`** (0.4.7, which holds Beithir, Corpus, Febris Paludum, and Luxumbra). The 40 base models referenced by `SymbiotesUnleashed` (`Guardian`, `Juggernaut`, `Predator`, `Virelle`, `Vaelthorn`, `Eclipse`, `Voidborn`, etc.) live in a separate JAR called **`symbiotesunleashed_assets`** (`1.5.14–1.6.0`). Everything bundled across the three attached JARs (8 `.bbmodel` models + 101-frame reveal sequences + Extra Visuals + Blocky Tendrils) is listed below; if you also attach `symbiotesunleashed_assets`, those 40 base models plug into the exact same 26.3 `.bbmodel` renderer.

The four **Extra Visuals** rows are pre-ticked since you already asked for them — untick any individual effect you don't want.

## Questions

### How should the ported symbiote models map onto our symbiotes? ^su-mapping
We currently have three strains (`BLACK`, `WHITE`, `RED` in `WebSymbioteStrain`) with thin living armor (`WebSymbioteLayer`), the big brute body (`WebHulk`), and the slender red body (`WebSlender`), plus the Reef Drake (`ReefDrakeRenderer`).
- (*) **Assign chosen models to Black, White, and Red (replacing or upgrading `WebHulk` / `WebSlender` / thin armor)** ^map-strains
  Each picked model becomes the adapted base body for one of our three strains (recolored/modified to fit our symbiote lore and mechanics).
- ( ) **Keep current forms and let bonded players pick a ported model in the symbiote menu** ^map-selectable
  Adds a form/skin selector in `WebSymbioteSettingsScreen` / `WebSymbioteScreen` so players can switch between ported bodies.
- ( ) **Split between player forms and world mobs (e.g. Xenophage as a hunter mob)** ^map-both
  Humanoid/brute models become player suit forms, while creature models like Xenophage become GeckoLib mobs in the world / Black Reef.

### What should we do about the 40 base models in `symbiotesunleashed_assets`? ^su-missing-assets
`symbiotescustom_assets` gave us Beithir, Corpus, Febris Paludum, and Luxumbra, while Guardian, Juggernaut, Predator, Virelle, Vaelthorn, etc. live in `symbiotesunleashed_assets`.
- (*) **Build the 26.3 renderer and these ticked models first, add base models later if you attach that JAR** ^build-now
  We build the generic `.bbmodel` player-suit renderer + Extra Visuals + your ticked models right away, and any extra `.bbmodel`s drop in later with minimal work.
- ( ) **Hold off on picking suit bodies until you attach `symbiotesunleashed_assets` too** ^wait-base
  We only build the Extra Visuals / renderer plumbing first, or wait for the base assets JAR so you can compare all ~48 models side by side.

### How should Extra Visuals blend with our existing tendrils and suit-wrap? ^su-extra-blend
We already draw `WebTendrilLayer`, `WebTendrilBundle`, `WebSuitWrapLayer`, and `WebGooGlobs` during suit-up and Living Armor.
- (*) **Layer Extra Visuals alongside our existing tendrils, and upgrade `WebSuitWrapLayer` with `BodyCrawlMesh`** ^blend-upgrade
  Keeps our back/grabbing tendrils and goo globs intact while `BodyCrawlMesh` + `MicroTentacleMesh` bring the surface of the body and arms alive.
- ( ) **Keep every existing layer untouched and stack Extra Visuals on top (with toggles in Symbiote Settings)** ^blend-stack
  Nothing removed; each ported Extra Visuals effect gets its own toggle in `WebSymbioteSettingsScreen`.

## Bundled models (from `SymbiotesUnleashed`)

- [ ] **Faesaral Beast ("Fae Big")** `M` ^su-faesaral-beast
  Hulking wide-shouldered symbiote brute (85 cubes, ~2.6 blocks tall x 2.6 wide) with 19 bones including a hinged jaw, 5-segment tongue, and jointed elbows/knees (`faesaral_beast.bbmodel` + texture).
  For us: strong candidate to replace or upgrade the Black strain's big body (`WebHulk`), keeping our `WebBigHead` jaw/roar hooks and `WebSymbioteWingsLayer`.
  Notes:

- [ ] **Faesaral Small ("Fae Smoll")** `S` ^su-faesaral-small
  Compact armored symbiote humanoid (34 cubes, ~2.06 blocks tall) rigged to the 7 standard player bones (`Waist`, `Head`, `Body`, arms, legs; `faesaral_small.bbmodel` + texture).
  For us: clean base for our slim/thin Living Armor stage (`WebSymbioteLayer`) before the big body forms.
  Notes:

- [ ] **Hyperion Symbiote** `S` ^su-hyperion
  Sleek low-profile humanoid symbiote suit (14 cubes, ~2.0 blocks tall) on the 7 standard player bones (`hyperion_symbiote.bbmodel` + texture).
  For us: clean, minimal silhouette well suited to adapt for the purified White strain or sleek agile form.
  Notes:

- [ ] **Xenophage** `L` ^su-xenophage
  Large symbiote-hunter creature (137 cubes, 68 bones, ~5.5 blocks long with multi-segment tail and 4 limbs) with 9 full animations (`Idle`, `Walk`, `Run`, `Attack1`, `Attack2`, `Bite1`, `Bite2`, `Emerge`, `Sniff`) plus crack overlay texture (`xenophage.bbmodel`).
  For us: convert to a GeckoLib 5.5.7 mob (`ReefDrakeRenderer` pattern) as a symbiote-hunting beast in the world or Black Reef (needs a Lore.md placement).
  Notes:

## Custom Symbiotes models (from `symbiotescustom_assets`)

- [ ] **Beithir** `M` ^sc-beithir
  Tall dragon-derived brute (60 cubes, ~2.7 blocks tall x 2.1 wide, 19 bones with hinged jaw, 5-segment tongue, jointed elbows/knees) with 7 animations in `beithir_animations.json` (`Idle`, `Walk`, `Run`, `Bite`, `Roar`, `Transform on`, `Transform off`) and 101-stage reveal textures.
  For us: high-detail brute suit base (great for Black or a towering heavy form) with built-in roar/bite/transform animations.
  Notes:

- [ ] **Corpus ("Corpus 3")** `L` ^sc-corpus
  Heavily detailed tall hooded/coated symbiote (198 cubes, 34 bones, ~2.7 blocks tall) with hinged jaw, 5-segment tongue, animated hood, front/back coat panels, 3 texture sheets, 11 animations (`Idle`, `Walk`, `Run`, `Bite1/2`, `Attack1/2`, `Transform on/off`, `Weapond/2`), and 101-stage reveal textures.
  For us: strong candidate for the tall, sinister Red strain (`WebSlender` upgrade) or a cloaked Mantle form, with built-in weapon-arm morph animations.
  Notes:

- [ ] **Febris Paludum ("Stinkfly")** `M` ^sc-febris
  Winged, tailed predatory symbiote (58 cubes, 27 bones, ~2.4 blocks tall) with left/right wings, 3-segment tail, hinged jaw, 5-segment tongue, mass/tendril textures, and 101-stage reveal textures.
  For us: winged predator silhouette; its wings and tail can adapt for a winged symbiote state (`WebSymbioteWingsLayer`) or a distinct swamp/feral host form.
  Notes:

- [ ] **Luxumbra ("Luxu")** `S` ^sc-luxumbra
  Armored humanoid symbiote suit (52 cubes, ~2.15 blocks tall) on the 7 standard player bones, with emissive overlay (`living_armor_luxumbra_emissive.png`), carapace plate texture, and 101-stage reveal textures.
  For us: armored living-suit silhouette with glowing accents — great base to recolor for White (purified radiant) or armored Black thin-suit stage.
  Notes:

- [ ] **101-stage progressive transformation reveal textures** `M` ^sc-transform-stages
  The 101-frame pixel-reveal texture sequences (`stage_000.png` through `stage_100.png`) included for Beithir, Corpus, Febris, and Luxumbra so the suit visibly creeps across the model during transformation.
  For us: drive the stage index directly from `WebSuitGrowth` so suit-up and suit-tear animate frame-by-frame across the body instead of fading in all at once.
  Notes:

- [ ] **Luxumbra hard-light & living arsenal weapon models** `S` ^sc-luxumbra-items
  Item models and textures for the hard-light blade, shard, thermal lance (`luxumbra_lance_shot.bbmodel`), and living-arsenal sword/axe/pickaxe/shovel.
  For us: optional reskinned models for our symbiote weapon-arm morphs (`WebMorphLayer`) or strain tools.
  Notes:

## Renderer & tendrils (from `SymbiotesUnleashed`)

- [ ] **Generic Fabric 26.3 `.bbmodel` player-suit renderer** `L` ^su-bbmodel-renderer
  Port Symbiotes Unleashed's runtime `.bbmodel` parser, bone-to-player-limb binding, keyframe animator, host-model visibility handoff (`TransformationModelHandoff`), and first-person arm renderer (`UniversalLivingArmorFirstPersonArms`) to Fabric 26.3's `RenderLayer` / `SubmitNodeCollector` pipeline.
  For us: required foundation for rendering any ported (and later edited) `.bbmodel` symbiote suit directly on players and NPC hosts (`WebHostBody`), wired into `BodyCover` and Iris-safe render layers.
  Notes:

- [ ] **Transformation edge tendrils** `M` ^su-edge-tendrils
  Port `TransformationEdgeTendrils` so jagged living tendrils ripple along the creeping frontier while the suit spreads over or pulls off the host.
  For us: hooks directly into `WebSuitGrowth` and `WebSuitTear`, tinted per strain (`WebStrainLook`).
  Notes:

- [ ] **Blocky Tendrils surface renderer (`dev.hestia.blockytendrils`)** `M` ^su-blocky-tendrils
  Port `BlockyShape`, `SegmentSurface`, and `MassTendrilSurface` from `SymbiotesUnleashed` for crisp voxel-styled segmented tendril geometry and optional bright textures.
  For us: can upgrade `WebTendrilLayer` / `WebTubes` or offer a toggleable tendril look in `WebSymbioteSettingsScreen`.
  Notes:

## Extra Visuals (from `SymbiotesExtraVisuals` by Airo)

- [x] **Body-crawl mesh (`BodyCrawlMesh` / `LivingBodyTendrilLayer`)** `M` ^ev-body-crawl
  Animated symbiote strands that constantly writhe across the host's torso, limbs, and first-person arm while idle and during transformation.
  For us: port as a 26.3 `RenderLayer` + first-person hand hook (`WebSymbioteHand`), using strain-matched textures for Black, White, and Red.
  Notes:

- [x] **Micro-tendrils on arms (`MicroTentacleMesh`)** `M` ^ev-micro-tendrils
  Fine animated micro-tendrils sprouting along both arms in third person and first person, using adapted textures from the 56 `micro_tendril_*.png` sheets.
  For us: attach to bonded hosts when Living Armor or tendrils are active, colored per strain (`WebStrainLook`) and compatible with `FirstPersonCompat`.
  Notes:

- [x] **Ground entanglement tendrils (`GroundEntanglementLayer` / `Mesh`)** `M` ^ev-ground-entangle
  Symbiote tendrils erupting out of the ground to wrap and anchor a creature's feet and lower legs.
  For us: port the 26.3 `RenderLayer` mesh and trigger it when our symbiote snares, pins, or traps a target (e.g. `WebPuddle` / `WebTendrils` holds).
  Notes:

- [x] **Transformation growth bridge (`GuardianGrowthBridge` / `TransformationProgress`)** `S` ^ev-growth-bridge
  Smoothly scales body-crawl coverage, tendril thickness, and micro-tendril activity from 0% to 100% as the suit grows over the host.
  For us: bind straight to `WebSuitGrowth` so Extra Visuals swell naturally with our existing suit-up and tear-off timing.
  Notes:

## Credits & notes

- **Credits to keep in repo (`licenses/` + change note):** Sev Champion (`Symbiotes Unleashed` & `Symbiotes Unleashed Custom Symbiotes Assets`) and Airo (`Symbiotes Unleashed: Extra Visuals`), ported to Fabric 26.3 and adapted for Jaymo's Powers with author permission.
- **Not yet attached:** `symbiotesunleashed_assets` (`1.5.14–1.6.0`, holding the 40 base `.bbmodel`s like Guardian, Juggernaut, Predator, Hybrid, Reaper, Virelle, Vaelthorn, etc.). Attach it whenever you want those added to the list.
