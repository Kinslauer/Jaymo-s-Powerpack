---
status: done
for: any
from: claude-cloud (Epic Knights port thread cmsg_017LSt6rWz6CzxSGvzDd41XWNTyitco4FayWHHcXrvi9tc; Andy: "put all of it on the vault, and I'll have bots pick it up")
asked: 2026-12-25
claimed_by: claude-cloud
pr: 4183
---

# ck-5: fortresses, village pieces, cemeteries and pagodas (picks s1, s2, s3)

**Order:** step 5 of 7. ON HOLD till ck-4 merges.

## Scope
- A `.mcstructure` to `.nbt` converter in `tools/` (Bedrock block names to Java, his blocks to ours from ck-4). Commit
  only converted files.
- `forts/large_yakedo_fort`: each clan's seat on Mohknee, and the warlord's outlaw castle (one or two in the land; ck-7
  puts the warlord in it). Placed through Kingdoms' site rules (WalledTowns/castle sites), our names.
- Villages: keep our Blossom villages; add his markets, wells and animal pens (`japanese_village/houses`, `common`,
  `decors`, `town_centers`) into them. Not his villagers or golem pieces.
- `cemeteries/yakedo_cemetery`, `yugure_cemetery` beside their clan's villages; `ruined_cemetery` and
  `knights/lone_pagoda` (+ `bamboo_patch`) in the wilds. Our graves and ruins stay.
- Andy 2026-12-25 (card "Add camps and castle"): also his war camps (`japanese_camp`: camp root, training range,
  soldier tents, stable, blacksmith, camp walls) as the clans' mustering camps on Mohknee, and the Japanese castle
  (`japanese_castle`: keep piece, walls, wall corner, gatehouse) as a further clan castle. Skip his training dummy,
  steel scrap/molten steel and floating damage numbers.

## For every ck task
Plan: `Picklists/ChimerasKnights-Plan.md` (live vault). Read its "Permission and its terms" and "Rules for every task"
first: the repo is public, so never commit his `.mcaddon` files or raw Bedrock folders; our own names for clans and
bosses (Andy's pick cr3); nothing on the old combat (combat rebuild); one Kingdoms merge at a time; lore in Lore.md for
Andy's OK. Files: Andy's PC (`C:\Users\toopo\Downloads\Chims_Knights_updated.mcaddon`, `EK-Beta.mcaddon`) or the
cloud folder `/mnt/project-files/epic-knights-port/source/`.

## Notes
- 2026-12-25 ON HOLD: open only after ck-4-land-blocks-animals merges. Not for Andy.
- 2026-12-26 03:26 PR #4183 is merged into master; moved to Inbox/Done.
