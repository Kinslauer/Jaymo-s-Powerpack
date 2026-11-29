---
status: done
task: combo-clash-string-rework
branch: claude/combo-clash-string-rework (worktree E:/wt/combo-string)
with:
pr: 2373 (part 1); part 2 built on claude/gallant-clarke-b39v9l (Agents/combo-clash-move-sets.md)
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
- 2026-11-29: PR #2373 (part 1): finisher knock 0.5/0.2, dash cancels swing and clears the blow wait, dash cooldown
  30 / 12 in a string, Z Fighter moves cycle in the string with riders, jump kick out of a forward dash. Built in CI
  only, not played. Dropped in combat mode: Verdant stretch, hold combo's own timing/step-in/rush, flying-move hops,
  finisher BlowClash.
- Part 2 to do: Webbed Fists, Boxing x3, katana forms, Chrono overclocked flurry, Sword Technique, Great Ape swipes,
  Better Combat swings, through `ComboClashCompat.ownSwing` made into a list of move sets; stack on part 1.
- 2026-11-29 06:04 PR #1 is merged into master; moved to Agents/Done.
- 2026-11-29: PR #2373 also has held hits (red: through guards, blocks and parries, 6 ticks more wind-up), yellow
  lunges (through plain blocks, not parries), the Verdant's held stretch and dash-kick stretch, ki-charged held hits.
  Part 2 handed to another agent (Andy: "the other started already"); this session wrote none of it. Andy's rulings
  for part 2: his per-set held hits and dash attacks as planned in the thread, and NPC reactions folded in (red: they
  dodge, their guards/blocks/parries don't stop it; yellow: parry or dodge; white: raise guard as the tell starts, in
  time it's a parry). Part 2 should build on `claude/combo-clash-string-rework` (`ComboClashCompat.ownSwing`,
  `beforeHit`, `heldTick`).
