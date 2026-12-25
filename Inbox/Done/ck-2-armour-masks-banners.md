---
status: done
for: any
from: claude-cloud (Epic Knights port thread cmsg_017LSt6rWz6CzxSGvzDd41XWNTyitco4FayWHHcXrvi9tc; Andy: "put all of it on the vault, and I'll have bots pick it up")
asked: 2026-12-25
claimed_by: codex-ck-2
pr: 4123
---

# ck-2: his samurai armour, masks and banners, wearable (picks k3, cr1) + his credit

**Order:** step 2 of 7. Open now (Kingdoms; ck-1 is the pack build, so they can run side by side).

## Scope
- From Chimera's Knights (`BP/items/Armour`, `RP copy/models/entity`, `RP copy/textures/models/armor`, `textures/items`,
  `attachables`): every piece as a wearable Kingdoms item beside the Ronin in `Armory`, his models and textures:
  - Daimyo samurai armour in black, blue, red and white, and the jinbaori over it: the BlossomLands plan's **lord's
    armour**.
  - Daimyo kabuto, horned, 7 crests each in red and black; eboshi kabuto (both, and black versions).
  - Ashen samurai armour, its 7 kabuto and the ashen oni mask: the plan's **shadow suit**.
  - Masks: crooked mask and crooked menpo (blue, red), gilded oni, hannya, noh, red oni, tengai mask and tengai menpo,
    wolf menpo.
  - Ronin attire in all its colours; the ronin mino (it overlaps our straw cape: ship it and say so in the PR).
  - **Skip** his sugegasa (our straw hat stays, Andy's pick k3).
  - Sashimono back banners (clan, big, ruined big) in red and black, worn and placed. Item names describe them ("red
    lacquer sashimono"); clan names come in ck-3.
- Fit MCA looks (wide arms, captured pose, memory `body-fit-mca-arms`); armour material, warmth (`armour-warmth`) and
  wear (`armour-wear`) like our other plate/lamellar; how they're made (smiths, Blossom steel) per the Armory's rules,
  no grid recipes for iron.
- **His credit** (first PR to ship his assets): theblackchimera first among the people in
  `assets/jaymospowers/texts/credits.json` (`MapMakersCreditsMixin`), e.g. "Created by theblackchimera" with his
  CurseForge, MCPEDL and Discord links from his pages; a mention in `README`; a `licenses/` note with his terms (free,
  never sold, no reupload of his Bedrock files). Lore.md: the lord's armour and shadow suit, for Andy's OK.
- **Not** the Bedrock Epic Knights' own eastern pieces: they're cleared (his 12-25 reply) and come next in ck-2b.

## For every ck task
Plan: `Picklists/ChimerasKnights-Plan.md` (live vault). Read its "Permission and its terms" and "Rules for every task"
first: the repo is public, so never commit his `.mcaddon` files or raw Bedrock folders; our own names for clans and
bosses (Andy's pick cr3); nothing on the old combat (combat rebuild); one Kingdoms merge at a time; lore in Lore.md for
Andy's OK. Files: Andy's PC (`C:\Users\toopo\Downloads\Chims_Knights_updated.mcaddon`, `EK-Beta.mcaddon`) or the
cloud folder `/mnt/project-files/epic-knights-port/source/`.

## Notes
- 2026-12-25 15:24 PR #4123 is merged into master; moved to Inbox/Done.
