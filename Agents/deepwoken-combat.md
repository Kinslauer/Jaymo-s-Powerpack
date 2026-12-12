---
status: done
task: Deepwoken combat gaps (evasive as vent, auto-parry, weight guard damage, shaky block, grips, armour hyper armor, spit taunt, wall bang, stealth prompt, string picks)
branch: claude/peaceful-bell-wesn5r
with: 
pr: 2907
mods: powers, kingdoms
versions: 
started: 2026-12-08
owns:
  - src/main/java/com/jaymospowers/combat/Guard.java
  - src/main/java/com/jaymospowers/combat/Tempo.java
  - src/main/java/com/jaymospowers/combat/Taunt.java
  - src/main/java/com/jaymospowers/compat/ComboClashCompat.java
  - src/main/java/com/jaymospowers/compat/BetterCombatClash.java
  - src/client/java/com/jaymospowers/client/hud/ContextHints.java
---
# Deepwoken combat gaps

**Task:** Andy's answers to the Deepwoken combat gap list (see Decisions 2026-12-08).

## Plan
- All ten answers plus the three extras (no grab bars, faint lock-on, instant animal lift).

## Notes
- Guard cost is damage x weapon weight (a judgement call, Andy to tune).
- Grip and String live on the ] wheel: no free letter key (12-07 combat-mode precedent).
- The vent wants a full Combo Clash evasive meter; Combo Clash's own evasive push can't be seen and may double up.
- Wall bangs don't see Kitchen ragdolls.
- Stealth: no fault found in the hold path (client hold, Combo Clash yields on sneak, server holds/unaware); the prompt
  only showed once already sneaking, and there was no takedown line. Now shown before sneaking, red kill / blue choke.
  If Andy still can't land it, ask which mob and weapon.
- String picks drive the Better Combat string set only; the katana forms and Sword Technique keep their own strings.

## Done
- Commits on claude/peaceful-bell-wesn5r; change note changes/powers/peaceful-bell-wesn5r.md. Built; not played.
