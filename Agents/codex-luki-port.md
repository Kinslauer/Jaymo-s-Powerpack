---
status: done
task: Port Luki Grand Capitals to 26.3
branch: hold-drop-to-throw-lasso
mods: pack
started: 2026-12-06
owns:
  - ports/lukis-grand-capitals/
---
Inspect data schemas and preserve existing pack generation.

Built port jar and integrated pack packaging. JSON and NBT custom references validated. No runtime launch; registry loading and terrain/settlement behaviour remain unverified. Full Gradle build pending at note write.

PR https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2832 merged after all five CI checks passed on 6980f8536e2ec8526e847f5ce6568413f006e211; no unresolved reviews. Full Gradle build also passed. In-game terrain appearance remains unchecked.
