# torn stumps from Limb by Limb
- **Torn stumps, necks and severed ends** in the body's own skin, drawn by Jaymo's Kitchen (ported from sh4de0's Limb
  by Limb): a lost arm or leg's stump, a headless body's collar and the severed part's own end replace the flat
  cross-section (`Dismembered`, through `TornLink`). Torn and varied per tear everywhere; short and even where a blade
  took the part. Skeletons' bone cracks; golems, slimes, magma, snow, wood, Stoneborn, spirits and the rest tear in
  what they're made of (the same kinds as the cut faces). With blood off the ragged shape stays in the skin's colours,
  darker inside (blood off drew no cut before). Streamer safe is as it was.
- **How a part came off** is now kept (`Dismember#CLEAN_CUTS`, synced, with a `jaymoskitchen.clean.<part>` tag for the
  Kitchen's corpses; `SeveredPart#clean`, `#tearSeed`): a blade in the striking hand, a power's own cut or a laser is
  clean; a blast, a crush, a knock, a beast's teeth, a shattered bone or a limb rotted or torn away is torn. Parts lost
  before this keep the torn look.
- A stump that has healed over (crusted, seared or mended shut, `Dismembered#SEALED`) keeps today's short stump with its
  cap from `WoundMarksLayer`, and no longer has the flat cut face drawn over that cap. A bound stump, a prosthetic, a
  waist halving, splits and shoulder-to-hip cuts, Bones, Gouges (no holes on a torn stump) and every body the Kitchen
  can't read (Fresh Animations' rebuilt models, GeckoLib mobs) keep the flat cross-section as before.
- Your own arm in first person is still the short stump it was.
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only.
