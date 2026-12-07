---
status: done
task: arsenal-rework-1
branch: claude/arsenal-rework-1
with: 
pr: 2852
mods: powers
versions: 
started: 2026-12-06
owns:
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalPower.java
  - src/main/java/com/jaymospowers/power/arsenal/HundredBlades.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalSeal.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalChains.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalLeaning.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalGuard.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalWing.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalWingMoves.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalBlinks.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalFall.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalGates.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalCannons.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalWingKit.java
  - src/main/java/com/jaymospowers/power/arsenal/ArsenalSurface.java
  - src/main/java/com/jaymospowers/power/arsenal/mixin/SlotMixin.java
  - src/client/java/com/jaymospowers/client/power/arsenal/ArsenalStanceKeys.java
  - src/client/java/com/jaymospowers/client/power/arsenal/ArsenalPowerClient.java
  - src/client/java/com/jaymospowers/client/power/arsenal/ArsenalChainsRenderer.java
  - src/main/resources/assets/jaymospowers/lang/parts/arsenal.json
  - src/main/resources/assets/jaymospowers/lang/parts/arsenal_blinks.json
  - changes/powers/claude-arsenal-rework-1.md
---
# Arsenal rework 1: Stance-driven controls, Rift Chains, Void Blinks & Flourish gate

**Task:** Implement all ticked rows in `arsenal-rework-1`: >90% Flourish gate on Hundred Blades & Rift Seal, craftable rummaged sticks/rocks, Rift Chains hold-to-bind / tap-to-yank-or-grapple, Far-stance Attendant Blades (`Shift + F` tap to summon, single `F` tap for orders/Closing Ring, no manual flying), Void Blinks on default keys in Footwork stance, Endless Fall on `Tap V` aimed at an enemy, and remove Sprint hijacks on core moves.

## Plan
- Gate `HundredBlades` and `ArsenalSeal` behind `>90%` Flourish (`Flourish.points(player) > Flourish.MAX * 90 / 100`).
- Add loose stone rock to Rummage junk pool and allow summoned sticks/rocks into crafting grids (`SlotMixin`).
- Rework `ArsenalChains` so holding `B` generates chains on the aimed foe, while tapping `B` pulls a bound foe to you or pulls you to a targeted block location (with chain/rift visuals in `ArsenalChainsRenderer`).
- Move `ArsenalWing` access exclusively to Far stance (`Shift + F` tap to summon / cycle formation, `Shift + F` hold for order wheel), put orders & Closing Ring on a single `F` tap, and remove manual flying (`STEER`) and `Sneak + V`/`X`/`B` wing hijacks.
- Move `ArsenalBlinks` (Blink, Blink Strike, Vanish, Sky Drop, Flicker) to Footwork stance on default keys (`R`, `B`, `Z`, `X`, `C`) instead of Sprint/Sneak; move `ArsenalFall` (Endless Fall) to `Tap V` aimed at an enemy in `ArsenalGates`; remove Sprint hijacks on core moves (`Sprint + G` Surface, `Sprint + V` Endless Fall).
- Update `lang/parts/arsenal.json` and add `changes/powers/claude-arsenal-rework-1.md`.
- Build Powers (`./gradlew.bat build --no-daemon`) and run `python tools/pr_checks.py`.

## Notes
- Keeping `ArsenalPower.java` edits focused on key routing and rummage so there is no conflict with `power-parity-0-shared`'s `flourish()` addition.

## Done
PR #2852 (https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2852), head 728afa0b30. Built Powers, pr_checks passed. Not played in game.
- Surface has no key until arsenal-rework-2 puts it on the travel wheel (it came off Sprint + G).
- Sprint + C (Rift Seal once ascended) kept, as ar-c-seal is ticked as is.
- Steered-blade digging (ArsenalWingKit.work) removed along with manual flying.
- 2026-12-06 20:44 PR #2852 is merged into master; moved to Agents/Done.
