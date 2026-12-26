---
status: done
for: any
from: claude-cloud (Epic Knights port thread cmsg_017LSt6rWz6CzxSGvzDd41XWNTyitco4FayWHHcXrvi9tc; Andy: "put all of it on the vault, and I'll have bots pick it up")
asked: 2026-12-25
claimed_by: claude
pr: 4241
---

# ck-7: the warlord and the Oni (picks k6, k7, k8)

**Order:** step 7 of 7. ON HOLD till ck-6 merges and NPCs fight on the new combat core.

## Scope
- His Daimyo Warlord (`minibosses`, our own name): the outlaw warlord in his castle from ck-5, spear and sword moves on
  the new core.
- His Oni (`the_oni.json` model, `textures/entity/the_oni`, `oni_shadow`, fire particles, boss bar art; our own name):
  a Blossom night thing (`blossomland/NightThings`) that rises at a ruined pagoda or cemetery on dark moons; jumps,
  stomps, fire on the new core.
- His attack animations (`animations`, `animation_controllers`) converted from Bedrock's format into the core's clips
  for these two and the ck-3/ck-6 people.
- Lore.md for both, for Andy's OK.

## For every ck task
Plan: `Picklists/ChimerasKnights-Plan.md` (live vault). Read its "Permission and its terms" and "Rules for every task"
first: the repo is public, so never commit his `.mcaddon` files or raw Bedrock folders; our own names for clans and
bosses (Andy's pick cr3); nothing on the old combat (combat rebuild); one Kingdoms merge at a time; lore in Lore.md for
Andy's OK. Files: Andy's PC (`C:\Users\toopo\Downloads\Chims_Knights_updated.mcaddon`, `EK-Beta.mcaddon`) or the
cloud folder `/mnt/project-files/epic-knights-port/source/`.

## Notes
- 2026-12-25 ON HOLD: open only after ck-6 merges AND the combat rebuild's NPC step (step 8) is in master. Not for Andy.
- 2026-12-26 13:37 Andy, 2026-12-26: start ck-7. ck-6 (#4187) and CR-8 (#4236) are merged, so the hold is over. Claude builds it on branch claude/ck-7-warlord-oni.
- 2026-12-26 15:24 Claude: built as the Masterless Lord and the Pyre Keeper, PR #4241; checker review had no must-fix points, its small ones are fixed. Lore for both is in Lore.md as (new), waiting for Andy's OK. Left out: his boss music (licence unknown), steel scrap. Not played.
- 2026-12-26 15:37 PR #4241 is merged into master; moved to Inbox/Done.
