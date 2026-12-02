# First person body stays on, carried limbs in the hand, no haze band at the render distance, corpse stumps spurt
- **First person**: First-person Model's "Toggle Firstperson" key sat on F5, the game's camera key, so each F5 press also
  switched your first-person body on or off. Back in first person after an odd number of presses it was off and you saw the
  game's plain grey arm instead. It comes off F5 once per install (`KeyConflicts` v17; Controls can set it again).
- **Carried limbs**: a severed head or limb is held in the right hand out ahead at hip height, gripped close (a head by the
  hair, a limb near its end), not swinging down by the feet. The hand follows the carrier's size. The third-person arm is
  held out to it, and the first-person hand sits higher. (`SeveredPart` hand numbers, `CarryPose.PART_ARM` and first-person hold)
- **Haze band**: with Distant Horizons in, Living Horizons' depth haze, soft world edge, aerial perspective and biome fog
  faded the near land into a pale band at the render distance while Distant Horizons' far land beyond stayed clear. Those
  four are switched off once per install while Distant Horizons is in (`LivingHorizonsPreset`; its settings screen, K, can
  turn them back on).
- **Arterial spurts**: a part coming off a body lying dead (cut off from its loot screen, struck off, torn away) leaves a
  stump that spurts the body's own blood in pulses, out of the stump and away from the body (straight up from a neck). Each
  pulse drains the body; the jets slow, shrink and come less often as the blood runs low, and stop when it's nearly gone.
  The body goes pale as it drains (Kitchen's grey wash, up to 3 of 4 levels) and stays so. Bodies with no blood never spurt.
  (`core/blood/CorpseArteries`, `KitchenCompat` part hook)
- Built; not played.
