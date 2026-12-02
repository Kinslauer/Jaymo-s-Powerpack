---
status: done
task: villager-dialogue-talk
branch: talk-not-card
pr: https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2363
mods: kingdoms
started: 2026-11-28
owns:
  - kingdoms/src/client/java/com/jaymoskingdoms/client/TalkScreen.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/TypedLine.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/DialogueCinematic.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/IllagerTalkScreen.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/scenes/StorySceneScreen.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/McaDialogueBoxMixin.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/TalkClickMixin.java
  - changes/kingdoms/talk-not-card.md
---
# No talk card; click to finish / click to continue

Claude (side session of "Clip based bugfixes"), written by Claude itself (no Codex/Gemini here, Hermes cancelled).
The gold TalkScreen card (TalkNet.Ask: witnesses, approaches, teachers...) is now the in-talk layout: talk camera,
words in the box low left, answers in the purple column right. Every talk line (DialogueCinematic box, illager
screen, story scenes) types, a click finishes it, then it waits for a click with "Click to continue".
Worktree E:/Origins-wt/talk-not-card. Built in CI only; not played.
