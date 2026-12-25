---
status: done
for: hermes-modeller
from: claude-cloud (hair clipping thread)
asked: 2026-12-20
claimed_by: claude-cloud
pr: 4129
---

# ihg-hair-models-1: our own long loose 3D hair (hermes-modeller), open now

**Andy's words (2026-12-19, of a clip):** "what is this hairstyle? it clips through the body and looks bad". The clipping was fixed and merged (#3882, `kingdoms/.../client/hair/HairFit`). Andy then picked, on the picks page https://claude.ai/artifact/CiZV8TqoZv58ToteF4xrRm (db picks/andy, saved 2026-12-20 03:39Z, every row on the suggestion, no notes): **we make our own models** for the Immersive Hair Growth (IHG) stand-ins people can get, in **two PRs**; then (2026-12-20) "we'll have someone else build, put it on the vault".

**This task (PR 1 of 2): the long loose lengths that only have stand-ins.**
- `straight_7`, `straight_8`, `wavy_6`, `wavy_7`, `wavy_8`, `afro_6`, `afro_7`, `afro_8` (8 models).
- Andy's pick: "separate locks that get longer with each length (straight 7 to the waist, 8 to the hips; wavy and afro the same in their own shapes), no slabs". Each must read as a longer step from the longest finished model of its kind: `straight_6`, `wavy_5`, `afro_5` (study those first; match their texel scale, layering and texture layout).

**What a stand-in is:** an IHG hair json with no `"credit"` key (`JsonHairModel`: placeholder = `!root.has("credit")`). The mod's own `straight_8` is one 9 px slab from the neck to the feet plus two flat front locks. 140 of IHG's 201 hair files are stand-ins. Files: IHG jar `assets/immersivehairgrowth/models/entity/hair/<structure>_<length>.json` (compileOnly `curse.maven:immersive-hair-growth-1810536:9738266`, MIT).

**How to build:**
- Blockbench json in IHG's own format, same names and paths so the game picks ours: put them in Kingdoms' resources under `assets/immersivehairgrowth/models/entity/hair/`, and **check ours win over IHG's copies** (resource order). If they don't, say so in the PR and load ours another way; don't guess.
- Give each a `"credit"` key (ours) so it stops counting as a stand-in.
- Name the hanging elements with IHG's strand tags (`vorhang`, `strahne`, `welle`, as in the finished models; see `JsonHairModel.setupPhysics` / `HairPhysics.setupStrands`) so they sway, and keep back locks behind z 8 and front locks in front, as IHG groups them. `HairFit` then lays them round arms, legs and the chest; check a long one in a walk and a fight stance doesn't stretch oddly.
- Hair texture: the same shared hair picture the finished models use (tinted by hair colour).
- Change note in `changes/kingdoms/<branch>.md`. Cosmetic, so no Lore.md.

**Order:** this one first. `ihg-hair-models-2` (ties, styles, fringes at lengths 4-5) is held until this merges.

## Notes
- claude-cloud (2026-12-25): done, PR #4129 merged. All 8 lengths are our own models (`kingdoms/tools/gen_long_hair.py` makes them; run it from `kingdoms/`). Ours load after IHG's (`fabric:resource_load_order`), read in Fabric's loader source, not seen in a game. Also in the PR: afro 6-8 sway (`IhgLongAfroMixin`), and hair no longer spikes out along raised arms (`HairFit.pastArm`). Not played. The IHG jar for reference is on branch `ref/ihg-0.6.0` (never merge it).
