---
status: done
for: any
from: claude-cloud (Epic Knights port thread cmsg_017LSt6rWz6CzxSGvzDd41XWNTyitco4FayWHHcXrvi9tc; Andy: "put all of it on the vault, and I'll have bots pick it up")
asked: 2026-12-25
claimed_by: codex-ck-1
pr: 4121
---

# ck-1: Magistu's Epic Knights into the pack (picks e1, e2, e3)

**Order:** step 1 of 7. Open now. Pack build + Powers smithing; touches no Kingdoms file except a comment.

## Scope
- Add **Epic Knights: Shields, Armor and Weapons 10.19** (Magistu, All Rights Reserved, Modrinth project L6jvzao4,
  version Z7zQJhDS, `epic-knights-26.3-fabric-10.19.jar`, mod id `magistuarmory`; needs Fabric API, Architectury
  >=22.0.5, Cloth Config >=26.3.159, all in the pack) to `build.gradle`'s pack mods the way Knight Armor and Weapons is
  listed: linked, never edited or bundled, with a comment saying so. Look up its CurseForge project and file ids for the
  `cf:` pair (cloud can't reach CurseForge). `gradlew checkPackMods` must pass.
- **e2 recipes and metals:** its metal weapons and armour lose their crafting-grid recipes (data overrides, as
  `data/knightarmorweapons/recipe` does) and are hammered at the Smithing Anvil instead, like
  `tinkering/smithing/KnightArmorForging` does for Knight Armor and Weapons. Its steel, tin, silver and bronze ingots and
  nuggets count as Powers' own (`tinkering/Tin`, silver, bronze, steel via `FoldedSteel`): one of each in play (tags,
  recipe swaps, loot swaps), so the player never holds two kinds of steel.
- **e3:** its weapons fight as plain vanilla items for now. No Better Combat preset (Better Combat is being dropped).
  If its own right-click block clashes with anything, note it for the combat rebuild's weapon-kinds step; don't patch
  old combat.
- `kingdoms/.../KnightsCompat.java`: its javadoc says neither mod has a 26.3 build; fix that (Epic Knights has one,
  Slavic Armory doesn't). Check every `magistuarmory:` id KnightsCompat names against the 10.19 jar
  (`assets/magistuarmory/models/item/`) and fix renamed ones, so folk really get dressed.
- Patch note + loading hint per `dev-facts`.

## For every ck task
Plan: `Picklists/ChimerasKnights-Plan.md` (live vault). Read its "Permission and its terms" and "Rules for every task"
first: the repo is public, so never commit his `.mcaddon` files or raw Bedrock folders; our own names for clans and
bosses (Andy's pick cr3); nothing on the old combat (combat rebuild); one Kingdoms merge at a time; lore in Lore.md for
Andy's OK. Files: Andy's PC (`C:\Users\toopo\Downloads\Chims_Knights_updated.mcaddon`, `EK-Beta.mcaddon`) or the
cloud folder `/mnt/project-files/epic-knights-port/source/`.

## Notes
- 2026-12-25 08:02 Jar audit: 243 metal grid outputs moved to the anvil, 62 equipped item ids and five decorations verified. The jar registers only the steel nugget alongside the four ingots. The combat rebuild's weapon-kinds step should check Epic Knights' own canBlock/onBlocked and shield use on right click. No clash confirmed without a playtest. No combat patches or presets.
- 2026-12-25 20:18 PR #4121 is merged into master; moved to Inbox/Done.
