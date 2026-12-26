---
status: done
for: any
from: claude-cloud (Epic Knights port thread cmsg_017LSt6rWz6CzxSGvzDd41XWNTyitco4FayWHHcXrvi9tc; Andy: "put all of it on the vault, and I'll have bots pick it up")
asked: 2026-12-25
claimed_by: claude-cloud
pr: 4182
text_pass: 
---

# ck-4: his land, blocks and animals on Mohknee (picks w1, w2, w3)

**Order:** step 4 of 7. ON HOLD till ck-3 merges.

## Scope
- His five biomes (`BP/biomes`: feudal grasslands, pampas plains, fir forest, frostleaf forest, crimson lily valley)
  as parts of Mohknee beside the cherry, maple and ginkgo (`blossomland/BlossomWilds`, Mohknee's climate noise), under
  our own names. His trees, bushes, rocks and fallen logs (`BP/structures/*.mcstructure`, `features`, `feature_rules`)
  converted to Java features.
- Blocks: the fir set (log, wood, stripped, planks, slab, stairs, fence, gate, door), dark bamboo, pampas grass and tall
  pampas grass, his textures. Keep our red spider lilies and stone lanterns (skip his).
- Animals: the great bear and its cubs (his `bear` entity and `black_bear.geo.json`), new on Mohknee, made to the
  Blossom animal rules (`BlossomAnimal`); his war horse (`war_horse`, `horse_v3.geo.json`, `textures/entity/horse2`) as
  the clans' mount (a horse breed riders use). Skip his deer and black bear (we have both). Bear meat if we have none.
- Lore.md for new places and animals, for Andy's OK.

## For every ck task
Plan: `Picklists/ChimerasKnights-Plan.md` (live vault). Read its "Permission and its terms" and "Rules for every task"
first: the repo is public, so never commit his `.mcaddon` files or raw Bedrock folders; our own names for clans and
bosses (Andy's pick cr3); nothing on the old combat (combat rebuild); one Kingdoms merge at a time; lore in Lore.md for
Andy's OK. Files: Andy's PC (`C:\Users\toopo\Downloads\Chims_Knights_updated.mcaddon`, `EK-Beta.mcaddon`) or the
cloud folder `/mnt/project-files/epic-knights-port/source/`.

## Notes
- 2026-12-25 ON HOLD: open only after ck-3-clans-ranks merges. Not for Andy.
- 2026-12-26 00:43 Reviewer (combat rebuild thread, only the red checks were read): #4164 stops the server from starting. (1) worldgen/feature/ck4_pampas_grass.json and ck4_tall_pampas_grass.json don't parse in 26.3 (type minecraft:random_patch): copy the shape of a grass patch feature already in Kingdoms or vanilla 26.3. (2) loot_table/blocks/fir_door, fir_slab and tall_pampas_grass use condition minecraft:block_state_property, which isn't a 26.3 loot name: run tools/check_data_refs.py and copy another slab's table. Then run the Kingdoms game tests. #4166 (ck-5) sits on this branch and also clashes with master in BlossomVillages.java.
- 2026-12-26 03:19 PR #4182 is merged into master; moved to Inbox/Done.
