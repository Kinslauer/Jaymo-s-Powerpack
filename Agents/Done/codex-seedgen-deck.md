---
status: done
task: Restore missing SeedGen on the Deck
branch: codex/seedgen-pack
pr: 2850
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

## Verified result (2026-12-06, checked 1:24 PM)
- The last server run (1:25-10:02 AM) did load SeedGen: the Distant Horizons class warning at 1:25:40 is SeedGen
  hook finding no Distant Horizons on the server (the pack keeps Distant Horizons client-only, notOnServer).
- The ~8:58 AM mods swap (fresh archive extraction, mods dir mtime 1970) removed the jar. The server was
  cleanly stopped at 10:02 AM and is down; nothing has loaded SeedGen since.
- Re-copied the client jar to ~/jaymos-server/mods (SHA256 4bd92eb6...806, matches). It loads on the next start.
- Permanent fix: PR #2850 (codex/seedgen-pack) adds SeedGen 0.9.1 for 26.3 (Modrinth 7hGTqcL4) to
  packModsNoCf, so the pack build, the player pack and the Deck mods all carry it. Verified: gradlew build
  and deckMods; the jar is in the Deck tar with the matching checksum. Not tested in game.
- Left: PR #2850 is not linked to its thread (link_pull_request 401). Vault sync is blocked in this session:
  powerpack_guard.py lowercases cwd via norm() but compares against mixed-case literals, so vault_sync.py is
  blocked even from the main checkout (its own recommended command); ACP refused the one-line fix to the hook.
- 2026-12-06 19:56 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-12-07 06:37 PR #2850 is merged into master; moved to Agents/Done.
