---
status: done
task: 
branch: claude/craft-wheel-charged-throw
with: 
pr: 2455
mods: Powers, Kingdoms
versions: 
started: 2026-12-01
owns:
  - src/main/java/com/jaymospowers/armory/ThrowPower.java
  - src/main/java/com/jaymospowers/armory/ChargedThrow.java
  - src/client/java/com/jaymospowers/client/CraftWheelSettings.java
---
# Crafting wheel setting and charged throws

**Task:** Andy asked for Beezz Craft Extended as a setting (an alternative to JEI and the crafting book), and Hold Drop to Throw KKP's throw so the throwing stick and other weapons get a throw that scales with level.

## Notes
- Worktree: C:/Users/toopo/wt/craft-throw. PR 2455 merged 2026-12-01 (Andy: "merge"). Built, not played.
- Beezz Craft is MIT: in the pack unchanged, off by default, button in Controls.
- Hold Drop to Throw KKP is all rights reserved, names no modpack permission, needs MC Hub KKP and has no level scaling, so it isn't added. Interactic Renewed (already in the pack) charges a throw on held Q; we hook that.
- Claude's calls, unconfirmed: "level" is the Strength level; a full draw adds 10% at Strength 0 up to 50% damage and 40% speed at 25; needs Thrower.
