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
- **F6**: four things sat on F6 at once (the game's debug options, Kingdoms' formation "next shape", the Web brute's
  Thunderclap and Scholar's import book). All four come off F6 once per install (`KeyConflicts` v17), and Thunderclap and
  "next shape" start with no key on new installs.
- **Asked for a missing key**: when a hint in the world names the key for something that has no key, a small window asks
  you to press the key (or middle/side mouse button) you want for it. Esc or "Not now" leaves it, "Never ask" stops asking
  about that one. Once a session each, never while another screen is open, and it waits for a calm moment (not in your
  first 3 seconds in a world or while you're being hurt). (`UnboundKeyAsk`, `UnboundKeyScreen`, `UnboundKeyAskMixin`)
- Built; not played.
