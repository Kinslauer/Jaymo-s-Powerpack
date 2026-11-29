---
status: done
task: theo-combat-final-hit-knockback
branch: claude/theo-combat-final-hit-knockback
with:
pr:
mods: powers
versions: powers 0.28.64
started: 2026-11-28
owns:
  - src/main/java/com/jaymospowers/compat/ComboClashCompat.java
  - src/main/java/com/jaymospowers/mixin/comboclash/CombatManagerMixin.java
  - changes/powers/combo-clash-finisher.md
---
# Combo Clash: the final hit knocks back less, a dash cancels a strike

**Task:** Andy (2026-11-28): the final hit of the combat mod (Combo Clash) combo should knock the target back less,
and dashes should be able to cancel strikes so you can chain with more mobility.

## Plan
- Combo Clash (comboclash 1.0.4, third-party, unmodified jar) has no knockback config and no API hook for it: its
  fourth blow throws the foe at (0, 0.42, 1.45) blocks a tick (`CombatManager.m1Hit`, case 3), and its dash refuses
  while any action runs (`CombatManager.dash`'s action gate; its client sends the dash freely).
- Cut the fourth blow's knock to half through the existing @Pseudo bridge (`CombatManagerMixin` on `m1Hit`,
  `ComboClashCompat.finisherKnock`), and cut the string with the existing give-way when a dash lands mid-strike
  (`CombatManagerMixin` on `dash`, `ComboClashCompat.dashCutsStrike`).

## Notes
- 2026-11-28: confirmed the exact spots in the shipped jar (javap): final-hit knock = `m1Hit` case 3
  `Vec3(0, 0.42, 1.45 + 0.45*knockbackBonus)` (its only use of `Compat.knockbackBonus`, the vanilla Knockback
  enchantment); dash gate = `dash()` returns while `state.action != NONE`; its client's DASH key sends the C2S
  action with no busy check.

## Done
- (working)
- 2026-11-29 00:08 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-11-29 Closed in the vault cleanup: no agent is running it; its Inbox task (if any) carries the work.
