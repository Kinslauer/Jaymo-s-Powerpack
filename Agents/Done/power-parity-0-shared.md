---
status: done
task: power-parity-0-shared
branch: claude/power-parity-0-shared
with: 
pr: 2845
mods: powers
versions: 
started: 2026-12-06
owns:
  - src/main/java/com/jaymospowers/api/Power.java
  - src/main/java/com/jaymospowers/combat/Flourish.java
  - src/main/java/com/jaymospowers/combat/SwapString.java
  - src/main/java/com/jaymospowers/combat/TwinStrike.java
  - src/main/java/com/jaymospowers/power/darktide/DarktidePower.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalPower.java
  - src/main/java/com/jaymospowers/power/cryo/CryoPower.java
  - src/main/java/com/jaymospowers/power/gravity/GravityPower.java
  - src/main/java/com/jaymospowers/power/smoke/SmokeVapour.java
  - src/main/java/com/jaymospowers/power/web/WebSymbiote.java
  - src/main/java/com/jaymospowers/power/xenoform/XenoformPower.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterPower.java
  - src/client/java/com/jaymospowers/client/EmotePose.java
  - src/main/resources/assets/jaymospowers/lang/parts/stylish_combat.json
  - changes/powers/claude-power-parity-0-shared.md
---
# Power parity 0: Shared hooks

**Task:** Implement the four ticked shared power-parity hooks (`sh-payouts`, `sh-modes-keep-string`, `sh-taunts`, `sh-teamups`), leaving `sh-looks` unticked.

## Plan
- Add `Power.flourish(ServerPlayer, int)` and migrate Darktide/Arsenal payouts out of `Flourish.tick`.
- Expose `SwapString.modeChanged(ServerPlayer)` and call it from mode transitions (Xenoform, Z Fighter, Smoke Vapour Form, Cryo Snow mode, Gravity Weightless, Web symbiote form).
- Generalise `EmotePose` taunt poses by power ID while keeping shared quips.
- Generalise `TwinStrike` into a power-pair finisher table for any two allied power users hitting the same foe within a few seconds, with a shared fallback finisher.

## Notes
- `sh-looks` is unticked — omitted.
- PR #2845 opened against `master`.

## Done
- Per-power Flourish payout hook (`Power.flourish`), mode-change string continuity (`SwapString.modeChanged`), per-power taunt poses (`EmotePose`), and generalised power-pair finishers (`TwinStrike`) implemented and built with `./gradlew.bat build --no-daemon` and `python tools/pr_checks.py`.
- Not played in-game.
- 2026-12-06 20:44 PR #2845 is merged into master; moved to Agents/Done.
