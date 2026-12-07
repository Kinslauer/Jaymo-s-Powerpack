---
status: done
task: look-switch-clutter
branch: claude/look-switch-clutter
with: 
pr: 2847
mods: powers
versions: 
started: 2026-12-06
owns:
  - src/client/java/com/jaymospowers/client/LookSwitch.java
  - src/client/java/com/jaymospowers/client/TextureLook.java
  - src/client/java/com/jaymospowers/client/PackResourcePacks.java
  - src/client/java/com/jaymospowers/client/LowEndMode.java
  - src/client/java/com/jaymospowers/client/bits/BiomeTitle.java
  - src/client/java/com/jaymospowers/client/hud/TipCard.java
  - src/client/java/com/jaymospowers/client/hud/TitleCard.java
  - src/client/java/com/jaymospowers/client/mixin/LookSwitchOverlayMixin.java
  - src/client/java/com/jaymospowers/client/mixin/LookSwitchToastMixin.java
  - src/client/resources/jaymospowers.client.mixins.json
  - changes/powers/claude-look-switch-clutter.md
---
# Switching the look doesn't pile things up

**Task:** Changing `/texturelook` or `/lowend` should show nothing but the change (no toast, no place title over chat, no white-bordered reload bar), and the reload shouldn't leave garbled textures on screen.

## Plan
- Add `LookSwitch` to serialize `/texturelook` and `/lowend` changes, suppress/clear HUD clutter (`ToastManager`, `TipCard`, `BiomeTitle`, `TitleCard`) during the switch and settle window, and own the reload overlay.
- Add `LookSwitchOverlayMixin` on `LoadingOverlay` so look-switch reloads draw a plain dark veil (no Mojang logo, no white-bordered progress bar) that fades smoothly once the reload completes, hiding mid-reload atlas swaps.
- Add `LookSwitchToastMixin` on `ToastManager` to suppress toasts and now-playing popups during look switches.
- Batch missing pack downloads in `PackResourcePacks` and `TextureLook.toReason` into a single `CompletableFuture.allOf` + single resource reload instead of firing one reload per downloaded pack, with a generation counter so a switch back to vanilla cancels stale downloads.
- Defer `LowEndMode.toggle` onto the client executor serialized with `LookSwitch`, update max mip levels and reload textures cleanly when `GraphicsPreset` changes mipmap/anisotropy/filtering before applying Iris shaders and Distant Horizons, and drop the chat feedback on `/texturelook vanilla|reason` and `/lowend on|off` (keeping bare `/texturelook` and `/lowend` status reports).

## Notes
- 2026-12-06: Claimed task and checked `Live/Agents/`; no file ownership conflicts.

## Done
- `/texturelook vanilla|reason` and `/lowend on|off` now switch quietly without piling up chat feedback, toasts/now-playing popups, tip cards, biome/place titles, or vanilla's Mojang red screen and white-bordered progress bar.
- Missing look packs download in parallel and apply in one single reload; `/lowend` serializes with reloads and updates max mip levels/textures before toggling Iris shaders and Distant Horizons, refreshing chunk geometry once done.
- Verified with `./gradlew.bat build --no-daemon` and `python tools/pr_checks.py` (11 changed files). Not played in-game.
- PR: https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2847
- 2026-12-06 20:59 PR #2847 is merged into master; moved to Agents/Done.
