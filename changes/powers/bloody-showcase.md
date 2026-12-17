# Bloody showcase - our blood in block pixels, streak drops, jets, sliders
Andy's picks from the "minecraft but it's BLOODY" video (2026-12-17).
- **Pixel stains** (`client/blood/KitchenStains`): pools, smears, drag trails, prints, lasting stains, wall marks, runs and ceiling marks paint into Jaymo's Kitchen's block-pixel stains instead of drawing round sprites. Everything ours decides stays: pooling and growth, trails mobs track, surfaces, steps, soak drips, magma glow (now block-lit pixels), rain/fire/wipe fades (passed on to Kitchen), door marks (Kitchen turns them). Without a new enough Kitchen the sprites draw as before.
- **Drops** fly as Kitchen's thin red streaks; into water they make Kitchen's layered cloud and red tint (`BloodCloud.spill`).
- **Arterial jets** (`BloodParticles.Spray.jet`): stump spurts (`Dismember.spurt`, necks included), bleeding corpse stumps (`CorpseArteries`) and cut bursts (`CutBurst`) draw lines where they land, up walls they meet.
- **Per-limb splats** (`BladeBlood.partSplat`, hooked in `KitchenCompat`): each limb of a body that lands hard throws a few drops while `CorpseArteries.hasBlood`.
- **Blood magic** drawing a stain smaller peels its pixels from the edge in (`BloodPuddle.paint` -> erode).
- **Sliders** (`BloodSettings.percent/opacity`): Video Settings has Blood 0-200% (0 is Off) and Blood opacity 30-100% sliders; the H menu's Blood section has the same in steps. The old Off/Light/Normal/Heavy are stops on the slider, presets still set them.
- Built; not played.
