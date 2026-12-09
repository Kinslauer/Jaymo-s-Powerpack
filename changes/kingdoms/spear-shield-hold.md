# Spear and shield guards hold the spear out, shield hand clear
- **Spear and shield**: a guard (or any NPC) with a spear and a shield no longer takes the two-handed polearm hold
  between swings. On the life story's realm cards the shield arm came across the body onto the shaft, its hand
  through the shield, and the spear hung point-down from the lowered hand. Now the game's spears keep the game's own
  held-out spear pose, and nothing is held in both hands while the other hand holds something (MobCombat.holdPose).
- **Figures never in the world** (realm cards, previews): a two-handed hold now plays on while the figure is drawn,
  instead of restarting at its first frame every tick (PalMobAnimator.tick).
- Checked in a cloud test game on the realm cards (spear held out ahead, shield at the side, no hand through it);
  not played in Andy's pack.
