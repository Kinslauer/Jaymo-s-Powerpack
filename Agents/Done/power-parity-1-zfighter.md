---
status: done
task: power-parity-1-zfighter
branch: t3/zfighter-power-parity
with: t3-code
pr: 2883
mods: powers
versions: 
started: 2026-12-07
owns:
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterPower.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterKi.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterChase.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterCombat.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterCombo.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterBattle.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterAirSlam.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterGrab.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterAfterimage.java
  - changes/powers/claude-power-parity-1-zfighter.md
---
# Power parity 1: Z Fighter

**Task:** Implement Z Fighter's 4 power-parity combat upgrades: Flourish ki payout and free top-tier Limit Break (`zf-payout`), combo finisher Knock & Chase with alternate flight-grab finisher (`zf-chase`), Flash Step behind or in front of lock-on target (`zf-step`), and high-Flourish automatic afterimage dodge (`zf-afterimage`).

## Plan
- `zf-payout`: Implement `ZFighterPower.flourish(player, tier)` to add ki/s per Flourish tier, and waive Limit Break health drain at top Flourish tier.
- `zf-afterimage`: In `ZFighterAfterimage`, intercept the first incoming hit at the top two Flourish tiers by blinking aside and leaving an afterimage decoy on a short internal cooldown.
- `zf-step`: In `ZFighterKi.step`, put `B` behind the lock-on/aimed target and `Back + B` in front of it out of melee swing range.
- `zf-chase`: Add `ZFighterChase` wired from `ZFighterCombat`, `ZFighterCombo`, `ZFighterBattle`, `ZFighterPower`, `ZFighterGrab`, and `ZFighterAirSlam` so combo finishers open a chase window for up to 3 faster `B` intercept strikes or an enhanced flight-grab slam finisher.

## Notes
- Branched cleanly from `origin/master` (which includes `power-parity-0-shared` #2845).
- Zero file overlap with `arsenal-rework-2` or `avatar-addon-2`.

## Done
- Opened PR #2883 (`https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2883`).
- Built Powers cleanly with `./gradlew.bat build --no-daemon` and passed `python tools/pr_checks.py`.
- Not yet played in-game.
- 2026-12-07 07:01 PR #2883 is merged into master; moved to Agents/Done.
