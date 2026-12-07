---
status: running
task: Look and Feel follow-ups from docs/LookAndFeel-Plan.md (title-screen-own f2, hit-weight-one-rule f3, missing-sounds)
branch: ccr-c59ee1b1-1pk97r
with: 
pr: 
mods: powers (+ ports/dynamicwaters)
versions: master 0762727d6d
started: 2026-12-07
owns:
  - ports/dynamicwaters/
  - src/main/java/com/jaymospowers/core/HitStop.java
  - src/main/java/com/jaymospowers/core/Impacts.java
  - src/main/java/com/jaymospowers/compat/ComboClashCompat.java
  - docs/LookAndFeel-Plan.md
---
# Look and Feel follow-ups

**Task:** Andy (cloud session, 2026-12-07): "Merge and continue to the next unfinished plan", then picked the Look and
Feel follow-ups. The ones that need no play: f2 title screen, f3 one hit-weight rule, the missing sounds.

## Notes
- One branch (the session's), so one PR for all of them rather than one each.
- f2 built: river moved to vanilla's panorama in the port, PanoramaMixin removed, title settings default off.
