---
status: stalled
task: Restore missing SeedGen on the Deck
branch: hold-drop-to-throw-lasso
started: 2026-12-05
owns:
  - docs/vault/Live/Agents/codex-seedgen-deck.md
---
# SeedGen missing on Deck
Andy reports SeedGen should be installed. Client Prism jar is distant-horizons-seedgen-0.9.1-26.3-fabric.jar, id seedrenderer. Deck mods directory has no seed jar; current checkout pack configuration has no SeedGen entry. Preparing existing client jar on Deck; no restart yet.

## Verified result
Copied the existing client jar into Deck mods; SHA256 matches: 4bd92eb6a05a73484da2a88c1fa76a9adc52ab5cb11600f739e4216cd0839806. Live log has no seedrenderer entry. Server not restarted, so activation remains unverified. No source changed or build run. Current checkout pack does not include this jar and deploy swaps the entire mods folder, so future deployments can remove it. Awaiting restart decision because Andy is playing.

## Notes
- 2026-12-06 01:17 No sign of work for 30 min: marked stalled (whoever ran it stopped).
