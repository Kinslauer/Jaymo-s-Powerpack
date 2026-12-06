---
status: done
task: Port Integrated Villages 1.4.0 to 26.3 and fix compatibility with the pack
branch: port/integrated-villages
pr: 2837
mods: powers
started: 2026-12-06
owns:
  - ports/integrated-villages/
  - worktree C:/Users/toopo/wt-integrated-villages
---
Data-only port on Integrated API 1.10.1 (Modrinth, added to packModsNoCf). build_port.py turns every Create/Supplementaries/Quark/FD block into vanilla (block-mapping.tsv), cleans items/entities/processors, merges pool additions, fixes two broken pool links. Built, checkPackMods and gradle build pass; not played.

## Notes
- 2026-12-06 Claude: PR #2837 open, waiting on CI, then merge.
- 2026-12-06 Claude: PR #2837 merged.
