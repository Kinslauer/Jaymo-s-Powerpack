# NPC fists punch twice as fast
- **Bare-handed NPC punches doubled** to match players' fists (Andy, 2026-12-22: "can you double the base fist attack speed?"): up in 1 tick, done the next, then a 0 or 1 tick rest in turn, 2.5 ticks a punch on average (was 2 up + 1 + 2 rest, vanilla's 5). A lesson's slower steps still slow a trainer down (`MobCombat` FIST_UPSWING 1, FIST_REST 0.5 with a carry).
- Bare hands get their own 2-tick charge instead of the 4-tick least charge every weapon waits for (`Blows` FIST_CHARGE), or the doubled pace would be held back to 5.
- The game's half-second hurt immunity on whoever they hit is unchanged, so their punches inside it still only land the part that beats the last one, as before.
- Built; not played.
