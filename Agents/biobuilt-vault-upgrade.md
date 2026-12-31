---
status: in-review
task: Upgrade Bio-built skins from the vault redesigns
branch: codex/biobuilt-vault-upgrade
mods: Kingdoms, Powers
started: 2026-12-30
owns:
  - src/main/java/com/jaymospowers/fight/Hold.java
  - src/main/java/com/jaymospowers/fight/Swing.java
  - src/main/java/com/jaymospowers/fight/BladeSweep.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Heritage.java
  - kingdoms/src/main/java/com/jaymoskingdoms/BioResponses.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/SeamedPlates.java
  - kingdoms/src/main/java/com/jaymoskingdoms/OpalineFlight.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/ValorFlightMixin.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/variant.json
  - kingdoms/src/client/java/com/jaymoskingdoms/client/OpalineWings.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/ValorClient.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/GravitasClient.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/message.json
  - src/main/java/com/jaymospowers/power/chrono/future/FutureAndroids.java
  - src/main/java/com/jaymospowers/compat/KingdomsCompat.java
  - src/main/java/com/jaymospowers/power/gravity/GravityWalk.java
  - src/client/java/com/jaymospowers/client/power/gravity/GravityWalkClient.java
  - src/client/java/com/jaymospowers/client/power/gravity/GravityWalkPose.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/BioTailEngulf.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/RubberEngulf.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/BioAbsorbPose.java
  - kingdoms/src/main/java/com/jaymoskingdoms/BioBuilt.java
  - kingdoms/src/main/java/com/jaymoskingdoms/HeritageVariants.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Prejudice.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ZFighterFolk.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/BioBudRenderer.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/McaBioFormLayerMixin.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/bio-variants.json
  - kingdoms/tools/gen_bio_forms.py
  - kingdoms/src/client/java/com/jaymoskingdoms/client/BioForms.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/heritage/bioform/
---
# Bio-built skins
Keep Seamed intact and implement the Brassbound and Opaline designs.

## Done
Local commit `2b806c3853` gives all six Brassbound and Opaline forms distinct faces, armor, tails and silhouettes. [[Bio-built redesigns]] includes the new offline preview. Seamed files match master byte for byte. Kingdoms built successfully. No in-game or low-end profiling run.

Local commit `22d27a0705` adds Hearthwoven and Dreadplate. Perfect Hearthwoven uses the player's own appearance and passes for human. The future's hostile Bio-built use the first armoured shell. The antagonist's story is deferred. The offline preview is in [[Bio-built redesigns]], and two new paragraphs await approval in [[Lore]]. Kingdoms built and packaged assets were verified. In-game visuals and NPC reactions have not been playtested.

Local commit `d63f86e0b6` gives every Dreadplate form and its buds four walking legs. A concealed appendage extends from the dominant forearm to absorb. Updated the model preview and [[Lore]]. Client compilation, texture checks and sampled walk poses passed. First-person contact and walking still need an in-game check.

Local commit `27f4d34c68` exposes the Dreadplate frame in Imperfect and adds partial plating in Semi-Perfect. The Perfect model and art stay unchanged. Updated the offline preview in [[Bio-built redesigns]]. Verified the packed texture coordinates, skin coverage and glow masks. No in-game run.

Local commit `97c87feca2` splits all four Dreadplate legs into articulated thighs, shins and feet. With Powers, the three forms grip walls and ceilings and hostile future Dreadplates can climb in pursuit. [[Bio-built redesigns]] includes the controls and offline gait preview. Checked 5,776 leg poses and the texture layouts. Surface transitions, NPC pursuit and foot contact still need a live playtest.

## Notes
- 2026-12-30 21:47 No sign of work for 30 min: marked stalled (whoever ran it stopped).

Local commit `5e030de446` widens the spider stance only on Imperfect. Semi-Perfect now stands three blocks tall at standard player scale, with a heavier frame and armour. Perfect keeps its existing size and model. Updated [[Bio-built redesigns]] with a shared-scale animation and [[Lore]] with the scouts and heavy shells. Verified 17,328 leg poses, texture coordinates, height math and Perfect geometry. In-game clearance and wall walking at the new scale still need a playtest.

Local commit `f5ea7b92e3` gives all five Semi-Perfect player forms uneven shoulders, a forward head and a heavier arm. Dreadplate has split jaw plates, knuckle guards and a hunched back. The second stage trades 20% speed for a stronger blow and better footing. Perfect recovers speed and keeps the knockback. Checked the stage logic in an isolated Java harness, the model textures and the offline previews. In-game feel and balance still need playtesting.

Local commit `048b963d18` grows six buds on the second Opaline tail and unfolds three pairs of crystal wings from beetle covers at Perfect. Only Perfect Opaline players gain innate flight. Kingdoms built successfully. Verified packaged classes, artwork, controls, 68 preview frames and isolated flight transitions. Updated [[Bio-built redesigns]] and [[Lore]]. No multiplayer, flight feel or low-end profiling run.

Local commit `ca8cabf3b8` adds Seamed's Adaptive Evolution and Brassbound's Furnace Overdrive. The held blow releases at full draw with a steam puff. [[Bio-built redesigns]] lists tuning and controls and shows the offline armour growth preview. Powers and Kingdoms built successfully. Checked packaged classes and assets, repeated hits and expiry, manual and full charge, airborne release and reset in an isolated harness. Live combat timing and low-end performance remain untested.
