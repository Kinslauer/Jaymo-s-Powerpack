---
type: picklist
source: choices the agent made in PR #2817 (otherworld-12b, the Savage biome family)
status: picked
page: https://claude.ai/artifact/UuzEbi1DSG43ApT6v6MRvw (db picks/andy)
created: 2026-12-06
tags: [inbox, picklist, otherworld-dnd]
---

# Savage lands: choices to check

PR #2817: two new biomes on the home continent, new worlds only. Mound veld is dry savanna with termite towers; thornwild is a rainy thicket of bushes, berries and vines with more spiders and a few witches. Its animal is the aardvark, which opens termite mounds; the mounds stock up only while dry grass or dead bush is near, and an over-eaten veld starves the aardvarks. Feed one a mound and every second feeding it scrapes up a small gift. The ruin is the Last Picket, a vine-grown palisade where the last of an old Retaking outpost died. CI green, not played. Each question starts on what the agent built.

## Questions

### The Savage lands' animal ^q-mob
**Andy's answer:** The aardvark plus a predator ^mob-predator
(note: are the models already made or ported?)
The agent skipped a pangolin (the armadillo already curls up) and a boar (we have WildBoar and the truffler).
- (*) **The aardvark, as built** ^mob-aardvark
- ( ) **The aardvark plus a predator** ^mob-predator
  A next patch adds a hunter of the veld (a hyena-like scavenger or a big cat), following the three rules.

### How much of the land is Savage ^q-amount
**Andy's answer:** As built ^amount-built
(note: in the proper continent or heat band)
- (*) **As built: patches of savanna and sparse jungle, never within 700 blocks of spawn** ^amount-built
- ( ) **More of it** ^amount-more
  Larger patches, and closer to spawn.
- ( ) **Less of it** ^amount-less

### Should the Savage lands count as hot? ^q-hot
**Andy's answer:** Yes ^hot-yes
Harsh lands (heat and thirst) don't know about them yet.
- (*) **Yes: hot like the savanna** ^hot-yes
  A small follow-up.
- ( ) **No** ^hot-no

## Rows

- [x] **Merge #2817: the Savage lands** `L` ^m-2817
  Biomes, termite mounds, the aardvark and the Last Picket. The aardvark's animations were scripted but never seen.
  Notes:
- [x] **A second Savage ruin** `M` ^more-structure
  A second structure for the family, as the Volcanic one has.
  Notes:
- [x] **Village styles and roads for the new biomes** `M` ^more-villages
  Villages that spawn in the Savage lands get their own look.
  Notes:
