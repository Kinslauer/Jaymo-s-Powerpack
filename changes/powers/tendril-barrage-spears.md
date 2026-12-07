# tendril barrage spears — every free tendril stabs in turn
- **All free tendrils attack**: `WebTendrilLayer` (`barrageSlots`, `onJob`) now rotates through every available, non-holding, non-walking tendril during `WebTendrilCombos.BARRAGE` (Held R + held M1) instead of only two — 5 for White, 7 for Black, 11 for Red (Carnage) — interleaved left and right from distinct angles around the body, synced to the server hit ticks, with waiting tendrils tucked out of the first-person view.
- **Carnage attacks fastest**: `WebTendrilCombos.barrageEvery` and `WebSymbioteStrains` scale stab cadence to tendril count (White every 10 ticks, Black every 7, Red/Carnage every 4).
- **Spear tips everywhere**: `WebTendrilLayer.blades` forms every stabbing tendril into a spear (`kind = 0`) instead of alternating spears and hooked claws, and `submitFirstPerson` now renders the spear tips during barrage.
- Built (`./gradlew compileJava compileClientJava`); not played.
