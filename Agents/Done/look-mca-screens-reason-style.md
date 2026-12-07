---
status: done
task: look-mca-screens-reason-style
branch: claude/look-mca-screens-reason-style
with: 
pr: 2851
mods: kingdoms
versions: 
started: 2026-12-06
owns:
  - kingdoms/src/client/java/com/jaymoskingdoms/client/McaCreatorStyle.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/CreatorTab.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/McaEditorPageAccessor.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/McaDestinyStyleMixin.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/McaEditorStyleMixin.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/McaEditorScreenBgMixin.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/McaEditorButtonMixin.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/McaEditorSliderMixin.java
  - kingdoms/src/client/resources/jaymoskingdoms.mca.client.mixins.json
  - changes/kingdoms/claude-look-mca-screens-reason-style.md
---
# MCA's name screen and editor in our style

**Task:** Style MCA's "Who are you?" name screen and character editor in the Reason look with the REASON title replacing MCA's banner, fix the preview head/figure showing dark, and skip the redundant second "Who are you?" prompt when the life story already ran.

## Plan
- Add `McaCreatorStyle` to draw the Reason dark backdrop, gold-framed panels (`Ui.panelFramed`), figure glow/shadow, the REASON title (`jaymospowers:textures/gui/title/reason.png`) in place of MCA's banner, and Reason-styled flat buttons/sliders.
- Add `McaDestinyStyleMixin` on `DestinyScreen` to replace the vanilla panorama/menu background with the Reason look, replace MCA's banner blit with the REASON title, tint the intro heading gold, and skip the redundant `"intro"` page into `"general"` when the life story was already told or skipped to `CreatorTab`.
- Add `McaEditorStyleMixin` on `VillagerEditorScreen` to force `LightCoordsUtil.FULL_BRIGHT` on preview render states in `createInventoryRenderState` (and ensure `EditorFigure` is bound) so the character's head/figure never renders as a dark box from sitting at `(0, 0, 0)`.
- Add `McaEditorScreenBgMixin`, `McaEditorButtonMixin`, and `McaEditorSliderMixin` (plus flat Reason buttons in `CreatorTab`) so MCA's character editor screens, buttons, tabs, and gene sliders match the Reason look.

## Notes
- 2026-12-06: Claimed task and checked `Live/Agents/`; no file ownership conflicts.

## Done
PR #2851 (https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2851). Reworked the first agent's draft: removed the EditorFigure bind at render (it would have clamped other villagers to your heritage), restyled buttons at extractDefaultSprite (covers icon buttons), used FlatButton in CreatorTab, kept subtitles on the in-world editor, added an isLayeredHairPage invoker to McaEditorPageAccessor. Built, pr_checks passed. Not played in-game; dark-head fix (full-bright light) unverified.
- 2026-12-06 21:16 PR #2851 is merged into master; moved to Agents/Done.
