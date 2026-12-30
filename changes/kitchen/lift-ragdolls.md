# Mobs held by telekinesis hang limp
- **Held up**: a mob a power holds in the air hangs from its chest (or its neck) in the real ragdoll, limbs trailing. The hold is a
  spring, lazier the heavier the mob, and dips as it takes the weight. It isn't dragged through blocks. A hold nobody renews lapses
  by itself (`MobRagdolls.hover`, `sink`, `stand`, `hovering`).
- **Dropped**: a mob let go from such a hold is hurt by its fall as anything else is, though it falls limp.
- The spring is from Vis's Halfblade, with permission (`licenses/halfblade`). Checked by `tools/ragdoll_sim`; not played.
