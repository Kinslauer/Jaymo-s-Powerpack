---
status: running
task: look-life-story-tidy
branch: codex/look-life-story
mods: kingdoms
started: 2026-12-06
owns:
  - kingdoms/src/client/java/com/jaymoskingdoms/client/LifeStoryScreen.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/StoryFigure.java
  - changes/kingdoms/look-life-story.md
---
# Life story layout cleanup
Fix empty icon boxes, clipped buttons, and panel overflow. Then pick up speech-bubble HUD overlap if still free. Build and PR; no game launch.

## Additional ownership
- kingdoms/src/client/java/com/jaymoskingdoms/client/ui/PickerLayout.java
