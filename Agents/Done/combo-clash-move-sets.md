---
status: done
task: combo-clash-move-sets
branch: claude/gallant-clarke-b39v9l
with:
pr: 2375 (merged 2026-11-29, squash e9ebbd2e930; carries #2373 too)
mods: powers
versions: powers 0.28.67
started: 2026-11-29
owns:
  - src/main/java/com/jaymospowers/compat/ClashMoveSet.java
  - src/main/java/com/jaymospowers/compat/BetterCombatClash.java
  - src/main/java/com/jaymospowers/compat/ComboClashCompat.java
  - src/main/java/com/jaymospowers/power/web/WebClash.java
  - src/main/java/com/jaymospowers/boxing/BoxingClash.java
  - src/main/java/com/jaymospowers/power/chrono/ChronoClash.java
  - src/main/java/com/jaymospowers/power/zfighter/ApeClash.java
  - src/client/java/com/jaymospowers/client/compat/BetterCombatClashClient.java
---
# Combo Clash string rework, part 2: the other seven move sets

**Task:** Andy (2026-11-29, Decisions.md): Webbed Fists, Boxing's three styles, katana forms, Chrono's overclocked
flurry, Z Fighter Sword Technique, Great Ape swipes and Better Combat weapon swings go into the 4-hit string too. Picked
up from #2373 (part 1) at Andy's "pickup 2373".

## Plan
- `ComboClashCompat.ownSwing` asks an ordered list of `ClashMoveSet`s; the first that fits throws the blow and owns
  its held/reach/damage/landed hooks. Order: Ape, Chrono, Web, Boxing, Z Fighter, katana, Sword Technique, Better Combat.

## Notes
- Built by Claude in the cloud session: Codex, Gemini and Hermes couldn't be reached from it (no T3 tool), Andy said go.
- Better Combat's client skips its AttackAnimation packet for the swinger (read from its bytecode), so the swinger
  gets our own `BetterCombatClash.Swing`.
- In combat mode the held Chrono flurry (fists and weapon) and Boxing's own click-a-punch stand aside for the string.

## Done
- 2026-11-29: also a Z Fighter mode adds a blow per tier to the string (1ecc291fc11), and powerup ground cracks by form, gradual then all at once (changes/powers/zfighter-powerup-cracks.md). First: commit 7256b104058 on `claude/gallant-clarke-b39v9l` (on top of #2373's 3 commits). Change note
  `changes/powers/combo-clash-move-sets.md`. `gradlew build` passes locally (Powers only; Kingdoms and Kitchen not
  touched). Not played: how each move looks mid-string, whether Combo Clash's reach suits the Great Ape's size, and
  whether its damage source is a player attack (Webbed Fists and the katana handle both ways) are unseen.
