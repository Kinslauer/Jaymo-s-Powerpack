---
status: done
pr: 4511
branch: claude/incursion-first-scene
updated: 2026-12-30
---

# Step 10: The scene for your first one

PR [#4511](https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4511) — open, ready for review, 9/9 CI checks passed on `cf48699`.

## What's built
- `FirstSkyScene` (Kingdoms) + `story_scenes/first_incursion.json` + `lang/parts/first-incursion.json`: plays once per player (`SEEN` attachment persisted across death) when a world falls on the Overworld and they are on foot under open sky near townsfolk.
- `Aftermath#skyLook` (Powers) + `PowersCompat#skyLook` (Kingdoms) orient the cutscene straight toward the falling world in the sky.
- Elevated `face` targets (`up > 3.0`) in `Staging`, new `"sky"` upward-tilting shot in `SceneCamera`, and fixed comment-stripping bug in `tools/story_scene_check.py`.
- Game test `firstIncursionScenePlaysOnceAndLooksUp` in `CutsceneTests`.

## Not checked
- Not played in-game; not tested in low-end mode.

## Notes
- 2026-12-30 07:33 PR #4511 is merged into master; moved to Agents/Done.
