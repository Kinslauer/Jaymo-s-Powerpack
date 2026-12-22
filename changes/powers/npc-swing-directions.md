# NPC blows come from their real swing
- **The swing decides the direction**: a fighter's blow now comes on the line and from the side of the swing it really throws (an overhead high, a riser low, a flat cut across from its side, a thrust in the middle), read from its animation (`combat/SwingPaths`, `AttackTells.lineForSwing`), so the body and the cue agree. A training partner held to one line keeps it.
- Kingdoms asks which line a trained fighter wants (`AttackTells.wantedLine`) and which side a duellist's weapon is on (`Sides.npcNext`).
- People no longer lean to a rule's side before a blow (`SidePose.NPC_LEAN` off); their held wind-up shows it.
- Built; not played.
