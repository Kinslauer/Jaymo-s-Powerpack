# Follow-up hits land
- (Andy, 2026-12-26: "yes", fix it everywhere) Fast follow-up blows were being swallowed by the pause after a hit: powers, weapons and mobs that meant to clear it cleared a different timer. Flurries, beams, held grinds, combos and finishers now land every hit they show. Only blows of the same kind less than half a second apart change.
- Hits stored up in stopped time all land when it starts again, where only the biggest did.
- **Toned down**, since every hit counts now: Gravitas's Barrage punches 3.3 (from 9.5), the Spinning Bonesaw's bites 40%, a grinding thrown weapon's bites 30% of the throw (from 40%), the web wrecking ball hits a foe every 12 ticks (from 8), and the tendril barrage does the same damage a second in every strain: faster stabs are lighter.
- Classes: `damageCooldownTime = 0` in place of `setInvulnerableTime(0)`; test `FollowUpHitTests`.
- Built, game tests run; not played.
