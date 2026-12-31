---
status: in-review
task: Make multi-view OpenCV visual QA standard for all 3D models
branch: codex/model-visual-qa
mods: tooling
started: 2026-12-31
owns:
  - AGENTS.md
  - docs/Craft-Guide.md
  - tools/model_qa/
---
# Model visual QA
Port the Opaline pilot, test other heritage looks and model formats, and document a fixed-camera review loop.

Local commit 31f34def96. Added AGENTS and Craft Guide instructions, adapters and tests.
119 six-view exports passed across master and the Bio-built branch. Four unit tests and Kingdoms build passed.
A copied Dragonblood horn offset was detected and restored. No player assets changed.
Offline poses approximate runtime. Use registered RGBA views for unsupported models. No game launch.
Draft PR https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4575
