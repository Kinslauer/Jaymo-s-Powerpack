# humanoid NPCs raise fighting stances in brawls, riots and pit fights
- **Melee aggression**: `Retaliation` brawlers, `Theft` rioters, and `FightPit` fighters now set `setAggressive(true)` while actively fighting and clear it when they calm down, flee, or finish a bout, so Powers' fighting stances and combat lock-on pick them up immediately.
- **Animation handoff**: `MobAnimations` marks active Better Combat swings and angling animations with `MobAnimations.SWINGING` so Powers' stances yield cleanly during swings, and `MobCombat.holdPose` (via `PowersCompat.sheathed` and `PowersCompat.fightingStance`) skips static two-handed holds while a weapon is holstered or while Powers poses a non-zombie humanoid's fighting stance.
- Built; not played.
