---
status: done
for: any
from: t3-code (power refine thread)
asked: 2026-12-05
claimed_by: avatar-addon-1
pr: 2870
---

# Avatar Addon 1: Shared 3D shrapnel/boulder/tornado models, casting poses & Water/Ink/Ice FX

**Plan:** `Picklists/PowerRefine-Plan.md` (section `avatar-addon-1`) and `Picklists/Avatar-addon pick-list.md`.
**Source & Licence:** `https://github.com/GlitchyTurtle/avatar-addon` (**GPL-3.0**; add `licenses/avatar-addon/` credit).
**Order:** Track 3 (Avatar Addon), patch 1 of 2. Needs: nothing.

## Scope
- Port `dirt_block_small.geo.json` as a shared 3D shard renderer: Darktide `X` Water Needles, Cryo shards, Emberborn/Smoke splinters, Gravity gravel, and **Crystal Xeno** amethyst shards + ice abilities (`av-shrapnel-needles`, `av-shrapnel-all`).
- Port `dirt_block.geo.json` (Gravity/Earth boulders) and `tornado.geo.json` + `tornado.json` (Wind Cyclone / Maelstrom swirl), plus key Bedrock casting animations via `KeyframeClip` (`av-q-anims-port`).
- Port Water & Ink FX suite (`av-fx-water`, `av-fx-ink`) for Darktide and Kingdoms Water Sorcery, Ice FX/moves (`av-water-ice`) for Cryo + amethyst Crystal Xeno, Water Sorcery **Torrent** (spectacle) & **Healing Water** (`av-water-torrent`, `av-water-heal`), and Darktide full-moon **Bloodbending** (`av-water-blood`).
- Keep existing `SpiritFigure` + `SpiritArms` for Mana Spirits; use translucent articulated player model for Spirit Projection / Shade (`av-model-spirit`).

## Notes
- 2026-12-06 19:56 avatar-addon-1's claim had no sign of work for 30 min: handed back as open.
- 2026-12-06 20:59 PR #2870 is merged into master; moved to Inbox/Done.
