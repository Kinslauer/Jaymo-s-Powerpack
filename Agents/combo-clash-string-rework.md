---
status: running
task: combo-clash-string-rework
branch: claude/combo-clash-string-rework (not made yet: plan waits on Andy's OK)
with:
pr:
mods: powers
versions: powers 0.28.67
started: 2026-11-29
owns:
  - src/main/java/com/jaymospowers/compat/ComboClashCompat.java
  - src/main/java/com/jaymospowers/mixin/comboclash/CombatManagerMixin.java
  - src/client/java/com/jaymospowers/client/compat/ComboClashClient.java
  - src/main/java/com/jaymospowers/power/zfighter/ZFighterCombo.java
---
# Combo Clash string rework: soft finisher, dash cancels, our moves in the 4 hits, fury

**Task:** Andy (2026-11-29): far less knockback on the combo's last hit; a dash to start or mid-combo cancels the
attack cooldown and hit recovery so dashes and hits chain; the Z Fighter hold-combo moves (and every other attack
animation set) play inside the 4-hit combo, cycling through the unlocked ones; and "the fury mechanic added with combo
clash". Plan first, shown in the thread; no code until he OKs it.

## Plan
- Plan posted in the thread 2026-11-29, waiting on Andy's answers (fury meaning, move sets, cycle, numbers).

## Notes
- Takes over the stalled `theo-combat-final-hit-knockback` (no branch or commits were left).
- Combo Clash 1.0.4 (latest) has no "fury" anywhere (jar strings, lang, CurseForge page).
- Finisher knock: `CombatManager.m1Hit` case 3, Vec3(0, 0.42, 1.45 + 0.45 x Knockback level), held in the target's
  `heldKnock` and applied after the hit-stop.
- Dash: `CombatManager.dash` refuses while `action != NONE` and before `dashReady` (50 ticks front/back, 30 side);
  finisher sets `m1Ready` 26 ticks out (`finishCooldown`), each blow ~7.

## Done
- (planning)
