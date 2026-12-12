---
status: done
task: look-voice-changer-update, look-one-dimension-prompt, look-autohud-hide-all, look-idle-camera
branch: claude/look-quick-fixes
with: 
pr: 2840
mods: powers, kingdoms, kitchen
versions: 
started: 2026-12-06
owns:
  - build.gradle (voice changer line only)
  - kingdoms/build.gradle (voice changer line only)
  - src/main/java/com/jaymospowers/compat/OneDimensionDefaults.java
  - src/client/java/com/jaymospowers/client/compat/OneDimensionAsk.java (new)
  - src/client/java/com/jaymospowers/client/mixin/GuiSetScreenMixin.java (new)
  - src/client/java/com/jaymospowers/client/compat/AutoHudLayers.java (new)
  - kingdoms/src/client/java/com/jaymoskingdoms/client/compat/AutoHudLayers.java (new)
  - kitchen/src/client/java/com/jaymoskitchen/client/compat/AutoHudLayers.java (new)
  - kitchen/build.gradle (Auto HUD compileOnly line only)
  - src/main/resources/fabric.mod.json, kingdoms/ and kitchen/ fabric.mod.json (entrypoint/mixin lines only)
  - src/client/resources/jaymospowers.client.mixins.json (one line)
  - src/client/java/com/jaymospowers/client/AfkCameraClear.java (new)
  - src/client/java/com/jaymospowers/client/mixin/afkcinematic/ (new)
  - src/main/resources/assets/jaymospowers/lang/parts/one_dimension_ask.json (new)
---
# Look quick fixes

**Task:** the four quick fixes from Andy's Reason look and feel pick list (2026-12-06): update the voice changer, ask "play as intended?" before One Dimension's settings, AutoHud on hides everything, the idle camera keeps the player in view.

## Plan
- One task at a time, each claimed in the Inbox; one PR for the four.

## Notes
- The other nine look-* tasks in the Inbox are open for anyone (Gemini included).

## Done
PR #2840. A new player gets no voice-changer update pop-up; after Create New World one question replaces One Dimension's settings (No still opens them); Auto HUD fades Powers', Kingdoms' and Kitchen's HUD pieces with their vanilla bars; the idle camera moves to a clear spot looking at you when a shot would stare into a block. Change notes: changes/powers|kingdoms|kitchen/look-quick-fixes.md. Built all three; nothing played in game yet.
- 2026-12-06 13:07 PR #2840 is merged into master; moved to Agents/Done.
