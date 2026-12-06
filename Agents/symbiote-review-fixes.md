---
status: done
task: Fix the ultrareview findings on PR #2169 (Symbiote 1.1.3)
branch: claude/symbiote-review-fixes
pr: 2800
mods: powers
started: 2026-12-05
owns:
  - src/main/java/com/jaymospowers/power/web/WebSymbioteSleep.java
  - src/main/java/com/jaymospowers/power/web/WebSymbioteReflexes.java
  - src/main/java/com/jaymospowers/power/web/WebAegis.java
  - src/main/java/com/jaymospowers/power/web/WebCarapace.java
  - src/main/java/com/jaymospowers/power/web/WebSymbiote.java (cling stamina line only)
---
Andy said yes to fixing 9 review findings (sleep walk loses suit, lava heave double charge / no cooldown / fire resistance,
reflexes break protected blocks, Carapace/Aegis Resistance + absorption, Aegis empowered bypass, totem pre-emptive, cling stamina).
Review PR #2799 closed and its branches deleted.

PR #2800 opened. Local gradle build passed. Not played. CI being watched (no Auto-fix tool in this session).
Merged 2026-12-05 at Andy's word (merged straight away, while Build Powers/Kingdoms were still running; local build had passed).
