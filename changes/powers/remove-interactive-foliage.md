# remove Interactive Foliage and SWAY API for now
- **Pack**: removed Interactive Foliage (`mc2-interactive-foliage`) and its library SWAY API (`sway`) from the modpack
  for now (`build.gradle`). Andy's spark profile `743RGSZGrl` (2026-12-30) still showed Interactive Foliage's
  `GpuFoliageRenderer` taking ~10% of the render thread even on its Low preset.
- `FoliagePreset` and Kingdoms' `FoliageWindMixin` stay in place as no-ops when the mod isn't loaded so it is easy to
  bring back later if wanted.
- Verified with `gradlew compileJava compileClientJava` and `tools/pr_checks.py`; not played in-game.
