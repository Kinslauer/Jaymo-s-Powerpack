---
status: in-review
task: look-life-story-tidy
branch: codex/look-life-story
mods: kingdoms
started: 2026-12-06
owns:
  - kingdoms/src/client/java/com/jaymoskingdoms/client/LifeStoryScreen.java
  - changes/kingdoms/look-life-story.md
  - kingdoms/src/client/java/com/jaymoskingdoms/client/ui/PickerLayout.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/SpeechBubbles.java
  - changes/kingdoms/look-speech-bubble.md
---
# Life story layout cleanup
Fix empty icon boxes, clipped buttons, and panel overflow. Then speech-bubble HUD overlap (look-speech-bubble-overlap), claimed separately on branch codex/look-speech-bubble. Build and PR; no game launch.

## Verification
Kingdoms build and PR checks passed (3 files). Footer space reserved in both placement and rendering; purse wraps before description; empty unselected icon frames removed while selected X marks remain. Text indent kept steady in X-marked lists; road description spacing kept. Kingdoms build passed. No game run.

## PR
https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2842

## Speech bubble PR
https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2843 (codex/look-speech-bubble): bubbles fade while their screen box overlaps HUD text (Xaero minimap+coords, rail, top zone, bottom band, F3). Kingdoms build and PR checks passed. No game run.
