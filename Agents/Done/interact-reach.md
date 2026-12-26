---
status: done
task: Show the yellow interaction box only in reach of right-click or X
branch: codex/interact-reach
pr: 3963
mods: kitchen
started: 2026-12-22
owns:
  - kitchen/src/client/java/com/jaymoskitchen/client/interact/InteractKey.java
  - changes/kitchen/interact-reach.md
---
# Interaction reach

## Done
Kitchen built. The outline and prompt use live block and entity reach even on ticks between scans. Held X drops its target on leaving reach. Passed 21 checks using the extracted reach predicates with simulated hitboxes. No client or server run.

## Notes
- 2026-12-26 00:44 PR #3963 is merged into master; moved to Agents/Done.
