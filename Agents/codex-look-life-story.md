---
status: running
task: look-life-story-tidy
branch: codex/look-life-story
mods: kingdoms
started: 2026-12-06
owns:
  - kingdoms/src/client/java/com/jaymoskingdoms/client/LifeStoryScreen.java
  - changes/kingdoms/look-life-story.md
  - kingdoms/src/client/java/com/jaymoskingdoms/client/ui/PickerLayout.java
---
# Life story layout cleanup
Fix empty icon boxes, clipped buttons, and panel overflow. Speech-bubble HUD overlap remains unclaimed: requires separate world-space/HUD integration. Build and PR; no game launch.

## Verification
Kingdoms build and PR checks passed (3 files). Footer space reserved in both placement and rendering; purse wraps before description; empty unselected icon frames removed while selected X marks remain. Root build running. No game run.
