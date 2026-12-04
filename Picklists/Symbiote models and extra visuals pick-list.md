---
type: picklist
source: Symbiotes Unleashed + Symbiote Biomass Library (1.5.14) + Custom Symbiotes Assets (0.4.7) + Symbiotes Extra Visuals (0.2.0)
url: https://www.curseforge.com/minecraft/mc-mods/symbiotes-unleashed · https://www.curseforge.com/minecraft/mc-mods/biomass-library · https://www.curseforge.com/minecraft/mc-mods/symbiotes-unleashed-extra-visuals
licence: Symbiotes Unleashed & Biomass Library & Custom Assets (Sev Champion / AiroSheanX64) ARR with Andy's author permission to port · Symbiotes Extra Visuals (Airo) ARR with Andy's author permission to port · verdict: port and adapt
status: picked
created: 2026-12-04
tags: [inbox, picklist, symbiote, visuals]
picked: 2026-12-04
---

# Symbiote models and extra visuals pick-list

All four JARs are now in hand (downloaded `SymbiotesUnleashedAssets-1.20.1-1.5.14.jar` from CurseForge project `1758557`). **All four are Forge 1.20.1**, so none run directly on 26.3 Fabric, but with author permission we can port the `.bbmodel` models, textures, runtime Blockbench suit renderer, and Extra Visuals meshes onto Fabric 26.3 (`RenderLayer` / `SubmitNodeCollector` and GeckoLib 5.5.7 for mobs) and then modify them for our **Black / White / Red** symbiotes.

Every `.bbmodel` across all four JARs (58 models total: 50 in Biomass Library + 4 bundled in main mod + 4 in Custom Assets) plus the renderer systems and Extra Visuals are grouped below. The four **Extra Visuals** rows and the **26.3 `.bbmodel` suit renderer** are pre-ticked — adjust any row as you like.

## Questions

### How should the ported symbiote models map onto our symbiotes? ^su-mapping
**Andy's answer:** Assign chosen models to Black, White, and Red (replacing or upgrading `WebHulk` / `WebSlender` / thin armor) ^map-strains
We currently have three strains (`BLACK`, `WHITE`, `RED` in `WebSymbioteStrain`) with thin living armor (`WebSymbioteLayer`), the big brute body (`WebHulk`), and the slender red body (`WebSlender`), plus the Reef Drake (`ReefDrakeRenderer`).
- (*) **Assign chosen models to Black, White, and Red (replacing or upgrading `WebHulk` / `WebSlender` / thin armor)** ^map-strains
  Each picked model becomes the adapted base body for one of our strains (for example Guardian/Venom -> Black, Predator/Carnage -> Red, Ravok/Anti-Venom -> White), modified to fit our lore and mechanics.
- ( ) **Keep current forms and let bonded players pick a ported model in the symbiote menu** ^map-selectable
  Adds a form/skin selector in `WebSymbioteSettingsScreen` / `WebSymbioteScreen` so players can switch between ported bodies.
- ( ) **Split between player forms and world mobs (e.g. Xenophage / pets as GeckoLib mobs)** ^map-both
  Humanoid/brute models become player suit forms, while creature/pet models become GeckoLib mobs in the world or Black Reef.

### How should Extra Visuals blend with our existing tendrils and suit-wrap? ^su-extra-blend
**Andy's answer:** Layer Extra Visuals alongside our existing tendrils, and upgrade `WebSuitWrapLayer` with `BodyCrawlMesh` ^blend-upgrade
We already draw `WebTendrilLayer`, `WebTendrilBundle`, `WebSuitWrapLayer`, and `WebGooGlobs` during suit-up and Living Armor.
- (*) **Layer Extra Visuals alongside our existing tendrils, and upgrade `WebSuitWrapLayer` with `BodyCrawlMesh`** ^blend-upgrade
  Keeps our back/grabbing tendrils and goo globs intact while `BodyCrawlMesh` + `MicroTentacleMesh` bring the surface of the body and arms alive.
- ( ) **Keep every existing layer untouched and stack Extra Visuals on top (with toggles in Symbiote Settings)** ^blend-stack
  Nothing removed; each ported Extra Visuals effect gets its own toggle in `WebSymbioteSettingsScreen`.

## Core iconic symbiote bodies (direct matches for our Black / White / Red)

- [x] **Guardian ("Venom")** `M` ^su-guardian
  Classic hulking symbiote brute (65 cubes, 2.50h x 1.75w, 30 bones with hinged jaw, back/arm tendril bones, and **17 animations** including Idle/Walk/Run/Bite1-2), plus host-cover, player-overlay, and progressive transform textures.
  For us: natural direct upgrade for the **Black** strain's big body (`WebHulk`), keeping our `WebBigHead` / `WebBloom` / `WebSymbioteWingsLayer` hooks.
  Notes:

- [x] **Predator ("Carnage")** `M` ^su-predator
  Tall, jagged, hyper-articulated killer symbiote (116 cubes, 2.73h x 1.44w, 77 bones with jaw and 5-segment tongue, **12 animations** including `Claw`, `Spear`, `Blade`, `Idle`, `Attack1`), plus `predator_weapons` and transform stages.
  For us: natural direct upgrade for the **Red** strain (`WebSlender`), tying its built-in Claw/Spear/Blade morph animations into `WebMorphLayer`.
  Notes:

- [x] **Ravok ("Anti-Venom")** `M` ^su-ravok
  Spiky white-and-black negative symbiote (48 cubes, 2.11h x 1.34w, 12 bones with articulated lower arms/legs) with transform and first-person transform texture stages.
  For us: natural direct upgrade for the purified **White** strain's suit/body.
  Notes:

- [x] **Agent ("Agent Venom")** `M` ^su-agent
  Heavy tactical armored symbiote suit (109 cubes, 2.00h x 1.02w, 7 player-matching bones) with transform + first-person transform stages (and optional `agent_golem` heavy 2.69h variant).
  For us: sleek tactical thin-armor form (`WebSymbioteLayer`) or disciplined high-bond suit mode.
  Notes:

- [x] **Negative ("Negative 1")** `S` ^su-negative
  Compact negative-strain humanoid body (46 cubes, 2.11h x 1.25w, 12 articulated limb bones) with third- and first-person transform textures.
  For us: clean alternate silhouette for the White strain's thin/mid Living Armor stage.
  Notes:

- [x] **All-Black Armor (+ Head Eye Template)** `S` ^su-all-black
  Symbiote-forged knightly dark armor (39 cubes, 1.52h x 1.07w, 11 bones) plus separate eye-template head overlay and body/head transform stages.
  For us: living dark-plate armor aesthetic (fits our Black Reef / medieval-fantasy pack tone really well).
  Notes:

## Guardian & brute symbiotes (Biomass Library + bundled + Custom Assets)

- [x] **Biohazard** `M` ^su-biohazard
  Heavy tendril-draped brute (99 cubes, 2.50h x 1.75w, 27 bones with jaw and back/arm tendrils, 9 animations) with host-cover and transform stages.
  For us: alternate heavy brute body or toxic/corrupted variant.
  Notes:

- [x] **Eclipse** `S` ^su-eclipse
  Tall sleek guardian brute (48 cubes, 2.47h x 1.34w, 17 bones with jaw + 5-segment tongue, 9 animations) and transform stages.
  For us: mid-weight guardian silhouette between thin suit and full brute.
  Notes:

- [x] **Netherrack** `M` ^su-netherrack
  Craggy magma/stone-plated guardian brute (73 cubes, 2.50h x 1.75w, 22 bones with jaw and tendrils, 10 animations) and transform stages.
  For us: heavy armored brute silhouette (great base for a hardened/carapace variant).
  Notes:

- [ ] **Rose** `M` ^su-rose
  Guardian brute (76 cubes, 2.52h x 1.56w, 21 bones with jaw + tongue, 9 animations) and transform stages.
  For us: alternate brute body with sculpted organic plating.
  Notes:

- [ ] **Virelle** `M` ^su-virelle
  Heavy thorned guardian brute (78 cubes, 2.64h x 1.79w, 22 bones with jaw + tongue, 9 animations) with thorn-tendril support (`VirelleThorns`) and transform stages.
  For us: barbed/spiky brute body that pairs well with `WebSpikeLayer` / Spike Burst.
  Notes:

- [x] **Viridian** `M` ^su-viridian
  Tall adaptive guardian brute (70 cubes, 2.70h x 1.56w, 20 bones with jaw + tongue, 9 animations) with biome-adapted and emissive texture sets.
  For us: tall brute form; its adaptive texture folders can inspire biome-reactive symbiote sheen.
  Notes:

- [x] **Hybrid** `M` ^su-hybrid
  Multi-strain brute (67 cubes, 2.44h x 1.56w, 26 bones with jaw + tongue, 9 animations) with host-cover and transform stages.
  For us: alternate brute body for mixed or evolved symbiote states.
  Notes:

- [x] **Voidborn** `M` ^su-voidborn
  Very broad-shouldered void brute (48 cubes, 2.47h x 2.50w, 17 bones with jaw + tongue, 9 animations) and transform stages.
  For us: massive wide-frame juggernaut silhouette.
  Notes:

- [ ] **Faesaral Beast ("Fae Big")** `M` ^su-faesaral-beast
  Wide hulking beast (85 cubes, 2.58h x 2.62w, 19 bones with hinged jaw, 5-segment tongue, jointed elbows/knees; bundled in main JAR).
  For us: feral wide-frame brute base.
  Notes:

- [x] **Beithir** `M` ^sc-beithir
  Tall dragon-derived brute (60 cubes, 2.72h x 2.10w, 19 bones with jaw, tongue, elbows/knees; from Custom Assets) with 7 animations (`Idle`, `Walk`, `Run`, `Bite`, `Roar`, `Transform on/off`) and 101-stage reveal textures.
  For us: towering draconic brute body with built-in Roar and Transform animations.
  Notes:

## Predator & stalker symbiotes (Biomass Library + Custom Assets)

- [x] **Cyanide** `S` ^su-cyanide
  Lean predator body (47 cubes, 2.44h x 1.56w, 17 bones with jaw + tongue, 9 animations) with host-cover and transform stages.
  For us: lean predator silhouette for Red or agile brute mode.
  Notes:

- [x] **Juggernaut** `M` ^su-juggernaut
  Heavy armored predator (76 cubes, 2.54h x 1.28w, 19 bones with jaw + tongue, 9 animations) and transform stages.
  For us: tall, dense charger silhouette for brute rushes (`WebBrutePose`).
  Notes:

- [x] **Nyctus** `M` ^su-nyctus
  Shadow-predator body (65 cubes, 2.59h x 1.62w, 17 bones with jaw + tongue, 9 animations) and transform stages.
  For us: shadowy night-stalker silhouette.
  Notes:

- [x] **Praetyr** `L` ^su-praetyr
  High-detail predator with blooming petal head (164 cubes, 2.44h x 1.31w, 29 bones including `Petal` head segments, 9 animations) plus full biome-adapted & transition texture sets.
  For us: matches our existing `WebBloom` splitting-head mechanic directly — huge upgrade for the panic/starving bloom head!
  Notes:

- [x] **Reaper** `S` ^su-reaper
  Tall gaunt predator (51 cubes, 2.66h x 1.44w, 19 bones with jaw + tongue, 9 animations) and transform stages.
  For us: tall, skeletal predator silhouette (fits Red's `WebSlender`).
  Notes:

- [x] **Vharaxis ("Apocalypse")** `L` ^su-vharaxis
  Hyper-detailed slender predator (183 cubes, 2.50h x 1.15w, 27 bones with jaw + tongue, 11 animations) with host-cover and transform stages.
  For us: ultra-detailed narrow monster silhouette for Red (`WebSlender`) or an apex/dominant boss form.
  Notes:

- [x] **Corpus ("Corpus 3")** `L` ^sc-corpus
  Heavily detailed tall hooded/coated symbiote (198 cubes, 34 bones, 2.73h, 11 animations including `Transform on/off` and `Weapond/2`, 3 texture sheets, 101-stage reveal; from Custom Assets).
  For us: cloaked/hooded predator silhouette that pairs naturally with our Mantle (`WebBodyLayer`) and Red/Black strains.
  Notes:

- [x] **Febris Paludum ("Stinkfly")** `M` ^sc-febris
  Winged, tailed swamp predator (58 cubes, 27 bones, 2.31h, left/right wings, 3-segment tail, jaw + tongue, 101-stage reveal; from Custom Assets).
  For us: winged predatory silhouette for a winged symbiote form or swamp-horror host.
  Notes:

## Royal, knight & slim humanoid suits (Biomass Library + bundled + Custom Assets)

- [x] **Prince ("Royal Symbiote")** `M` ^su-prince
  Regal articulated symbiote (68 cubes, 2.44h x 1.44w, 17 bones with jaw and elbows/knees, 9 animations) with host-cover and transform stages.
  For us: noble/crowned symbiote form (fits dominant-bond or sovereign look).
  Notes:

- [x] **Vaelthorn** `M` ^su-vaelthorn
  Wide-shouldered royal symbiote (91 cubes, 2.44h x 2.97w, 8 bones) with biome-adapted textures (aquatic, arid, cave, frost, sculk, thermal, umbral, end, darkness) plus spear/thorn blade tip models.
  For us: ornate royal silhouette; great reference for biome-adaptive textures and tendril spear tips.
  Notes:

- [x] **Veyl ("Bamboo Hatted Veyl")** `M` ^su-veyl
  Tall hat-wearing royal symbiote (52 cubes, 2.94h x 1.31w, 21 bones with jaw + tongue, 2 animations) with player-overlay and transform stages.
  For us: distinctive tall wandering-ronin symbiote silhouette.
  Notes:

- [x] **Thalasel** `M` ^su-thalasel
  Tall royal brute (60 cubes, 2.66h x 1.70w, 18 bones with jaw and elbows/knees, 10 animations) and transform stages.
  For us: alternate tall heavy royal body.
  Notes:

- [x] **Maeve / Mirra / Nexus / Plasma** `M` ^su-royals-misc
  Four additional tall royal humanoid bodies: **Maeve** (39 cubes, 2.47h, 9 anims), **Mirra** (39 cubes, 2.55h, 9 anims), **Nexus** (56 cubes, 2.56h), and **Plasma** (55 cubes, 2.53h, 9 anims), each with transform stages.
  For us: slim-to-medium alternate body options — write in Notes if you only want specific ones from these four.
  Notes:

- [x] **Golden Knight** `S` ^su-golden-knight
  Armored knight symbiote (36 cubes, 2.00h x 1.16w, 12 articulated limb bones) with transform stages.
  For us: medieval knightly living-armor silhouette (great fit for Kingdoms/medieval armor feel).
  Notes:

- [x] **Maul / Orryx / Vespera** `S` ^su-negatives-misc
  Three compact Negative-family suits: **Maul** (50 cubes, 2.00h, 9 anims), **Orryx** (36 cubes, 1.53h, 9 anims), and **Vespera** (35 cubes, 2.25h, 9 anims), each with transform stages.
  For us: smaller/slimmer thin-armor variants — write in Notes if you only want specific ones.
  Notes:

- [x] **Faesaral Small / Hyperion / Luxumbra** `S` ^su-slim-suits
  Three 7-bone player-scale thin suits: **Faesaral Small** (34 cubes, 2.06h), **Hyperion** (14 cubes, 2.01h), and **Luxumbra** (52 cubes, 2.15h, emissive overlay + 101-stage reveal + optional hard-light/living-arsenal item models).
  For us: clean thin Living Armor bases (`WebSymbioteLayer`) — note which of the three you want.
  Notes:

## Creatures, pets, weapons & lab props

- [x] **Xenophage** `L` ^su-xenophage
  Large symbiote-hunter monster (137 cubes, 68 bones, ~5.5 blocks long with segmented tail) with 9 full animations (`Idle`, `Walk`, `Run`, `Attack1/2`, `Bite1/2`, `Emerge`, `Sniff`) and crack overlay (`xenophage.bbmodel`).
  For us: convert to a GeckoLib 5.5.7 mob (same pipeline as `ReefDrakeRenderer`) as a symbiote-hunting predator (needs a Lore.md placement).
  Notes:

- [x] **Symbiote pets (Doggo, Cat, Parrot)** `M` ^su-pets
  Three bonded animal models: **Symbiote Doggo** (77 cubes, 5 anims), **Symbiote Cat** (48 cubes), and **Symbiote Parrot** (48 cubes, 3 anims), each with progressive build textures.
  For us: let a bonded symbiote coat/bond with tamed wolves, cats, or parrots (the way `WebSymbioteSteed` already reaches into ridden horses!).
  Notes:

- [x] **Symbiote weapon models (Spearblade, Vaelthorn Spear/Thorn Tentacle, Predator Weapons)** `M` ^su-weapons
  Dedicated Blockbench weapon/tendril-blade models (`spearblade`, `vaelthorn_tip_blade`, `vaelthorn_thorn_placement_guide`, `predator_weapons`, `luxumbra_lance_shot` + living arsenal).
  For us: plug into `WebMorphLayer` (weapon-arm morphs) and `WebTendrilLayer` tips for sharper, strain-distinct blades and spears.
  Notes:

- [x] **Lab containment props (Incubator, Glass Tube, Cable)** `S` ^su-lab-props
  Three block/prop `.bbmodel`s (`incubator`, `glass_containment_center`, `glass_transfer_tunnel`).
  For us: optional containment/display furniture for jarred symbiotes (we already have `WebSymbioteJar` and Chrono's future).
  Notes:

- [x] **Anti-Symbiote Nano Suit & gear (Nano Suit, Jetpack, Dragonfly Wings, Eye Module, Nano Blade)** `M` ^su-nano-tech
  Five tech-armor models (`nano_suit`, `nano_suit_jetpack`, `nano_dragonfly_wings`, `nano_eye_module`, `nano_blade`) with damage/reveal textures.
  For us: optional anti-symbiote / future-era hunter gear (fits Chrono's future alongside TaCZ/Butterfingers rather than medieval Overworld).
  Notes:

## Renderer, transforms & Extra Visuals

- [x] **Generic Fabric 26.3 `.bbmodel` player-suit renderer** `L` ^su-bbmodel-renderer
  Port Symbiotes Unleashed's runtime `.bbmodel` parser, bone-to-player-limb binding, keyframe animator, host-model visibility handoff (`TransformationModelHandoff`), and first-person arm renderer (`UniversalLivingArmorFirstPersonArms`) to Fabric 26.3's `RenderLayer` / `SubmitNodeCollector` pipeline.
  For us: foundation required to render any ticked `.bbmodel` suit directly on players and NPC hosts (`WebHostBody`), wired into `BodyCover`, `WebSuitGrowth`, and Iris.
  Notes:

- [x] **Progressive transformation reveal textures & host-cover stages** `M` ^su-transform-stages
  Use the multi-stage pixel-reveal texture sequences (`*_transform`, `*_host_cover_transform`, `*_player_overlay_transform`) so the suit visibly creeps across the model and skin frame-by-frame.
  For us: drive stage index directly from `WebSuitGrowth` and `WebSuitTear` instead of a flat fade-in.
  Notes:

- [x] **Transformation edge tendrils** `M` ^su-edge-tendrils
  Port `TransformationEdgeTendrils` so jagged living tendrils ripple along the creeping frontier while the suit spreads over or tears off the host.
  For us: hooks directly into `WebSuitGrowth` and `WebSuitTear`, tinted per strain (`WebStrainLook`).
  Notes:

- [x] **Blocky Tendrils surface renderer (`dev.hestia.blockytendrils`)** `M` ^su-blocky-tendrils
  Port `BlockyShape`, `SegmentSurface`, `MassTendrilSurface`, and `VirelleThorns` for crisp voxel-styled segmented tendril geometry.
  For us: upgrade `WebTendrilLayer` / `WebTubes` or offer as a tendril style in `WebSymbioteSettingsScreen`.
  Notes:

- [x] **Extra Visuals: Body-crawl mesh (`BodyCrawlMesh` / `LivingBodyTendrilLayer`)** `M` ^ev-body-crawl
  Animated symbiote strands that constantly writhe across the host's torso, limbs, and first-person arm while idle and during suit-up.
  For us: port as a 26.3 `RenderLayer` + first-person hand hook (`WebSymbioteHand`), using strain-matched textures for Black, White, and Red.
  Notes:

- [x] **Extra Visuals: Micro-tendrils on arms (`MicroTentacleMesh`)** `M` ^ev-micro-tendrils
  Fine animated micro-tendrils sprouting along both arms in third person and first person, using adapted textures from the 56 `micro_tendril_*.png` sheets.
  For us: attach to bonded hosts when Living Armor or tendrils are active, colored per strain (`WebStrainLook`) and compatible with `FirstPersonCompat`.
  Notes:

- [x] **Extra Visuals: Ground entanglement tendrils (`GroundEntanglementLayer` / `Mesh`)** `M` ^ev-ground-entangle
  Symbiote tendrils erupting out of the ground to wrap and anchor a creature's feet and lower legs.
  For us: port the 26.3 `RenderLayer` mesh and trigger it when our symbiote snares, pins, or traps a target (`WebPuddle` / `WebTendrils` holds).
  Notes:

- [x] **Extra Visuals: Transformation growth bridge (`GuardianGrowthBridge` / `TransformationProgress`)** `S` ^ev-growth-bridge
  Smoothly scales body-crawl coverage, tendril thickness, and micro-tendril activity from 0% to 100% as the suit grows over the host.
  For us: bind straight to `WebSuitGrowth` so Extra Visuals swell naturally with our existing suit-up and tear-off timing.
  Notes:

## Credits

- **Credits to keep in repo (`licenses/` + change note):** Sev Champion / AiroSheanX64 (`Symbiotes Unleashed`, `Symbiote Biomass Library`, `Symbiotes Unleashed Custom Symbiotes Assets`) and Airo (`Symbiotes Unleashed: Extra Visuals`), ported to Fabric 26.3 and adapted for Jaymo's Powers with author permission.
