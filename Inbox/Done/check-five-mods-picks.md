---
status: done
for: any
from: Claude (Show the kanban board thread)
asked: 2026-12-09
claimed_by: Claude (Check Five mods picks thread)
pr: 3034
---

# Check the Five mods picks: build what's missing

**Andy's words:** on the Leftover Plans page (2026-12-09, https://claude.ai/artifact/M9s3qotc87Uq7Bz5cLzPrF): "Check row by row".

**What's wanted:** `Picklists/Five mods pick-list.md` (2026-11-08) had rows ticked, but no PR or MODLOG entry carries its name, so some
rows may have been built under other names and some not at all. Go through every ticked row against the code, the
codemap, the MODLOGs and merged PRs (search by every likely name, per CLAUDE.md's "Never claim something is missing
without searching"). Write the result into this task's Notes, one line per row: built (with the PR or class) or missing.

**Then:** for the missing rows, ask Andy the open choices on one pick page (his format: a saved page with a Save button,
suggestions preset) before anything is built. Don't build from this task directly.

## Notes
- 2026-12-09 16:43 Audit 2026-12-09 (Claude, Check Five mods picks thread), against master 6ffaea4f1, the codemaps, Decisions.md, Inbox/Done and the merged PRs. 14 ticked rows:
- 2026-12-09 16:44 rw-split: decided, nothing to build. Physics and look are one system; Andy accepted that (Decisions 2026-11-08).
- 2026-12-09 16:44 rw-vulkan: done by Andy. He trial-launched it 2026-11-09: "way too laggy, scratch this" (Decisions 2026-11-09). Not in build.gradle.
- 2026-12-09 16:44 rw-perf: dropped with the mod (scratched 2026-11-09).
- 2026-12-09 16:45 rw-streams: decided, Streams Reflowing owns water (Decisions 2026-11-08). Moot since the mod was scratched.
- 2026-12-09 16:45 dt-wait: parked as decided. Still no 26.3 Fabric build on 2026-12-09 (newest Fabric file is 1.21.1, 1.7.2-BETA, June 2026). Not in build.gradle.
- 2026-12-09 16:45 dt-felled: settled. Felled ships and is extended by FelledCompat (PR #1084); Dynamic Trees parked.
- 2026-12-09 16:45 dt-worldgen: parked with dt-wait, nothing to check until a port.
- 2026-12-09 16:46 sd-canteen: built. PR #1176 (WaterskinItem tiers LEATHER 3, IRON 6, DRAGON 8 cleans), redesigned looks PR #2124.
- 2026-12-09 16:46 sd-parasite: built. PR #1165 (ParasiteEffect, Thirst), treatment PR #1215 (tag cures_parasite: hot chocolate, willow-bark tea, chamomile tea), later WaterQuality/FoulWater. Andy's "treatment methods" covered.
- 2026-12-09 16:46 sd-blight: built. PR #1166 (core/mobs/BlightMobs, BlightSpawnMixin, tag can_be_blighted), still registered in JaymosPowers.
- 2026-12-09 16:47 sd-hearts: built. PR #1210 (core/wounds/HeartCrystals, HeartHud, ore_heart_crystal placed feature), art PRs #1167 + #1230. Lost on death as an extra revive, cap 5 hearts, as Andy ruled.
- 2026-12-09 16:47 td-knife: PART BUILT. PR #1204: ToolType.KNIFE + TraitEffects metal mark (cobalt poison, slimesteel slow, manyullyn weakness, queen's slime fire, hepatizon wither), metals obtainable (cobalt ore, alloys in Melting). MISSING: no items/tinker_knife.json or models/item/tinkering/knife/ (the knife draws as the missing texture), no part models for cobalt/manyullyn/queen_slime/hepatizon on any tool (0 files), and the tinkered knife isn't in jaymoskitchen:knives or c:tools/knife so it can't cut on the board. Review of 2026-11-09 flagged this; the PR merged before it was fixed.
- 2026-12-09 16:47 td-melt: built without new code. MeltingRecipes derives melting from crafting recipes (pot, frying pan, saucepan, the metal knives); noted in kitchen-brick-split.
- 2026-12-09 16:47 td-cut: built. Cakes, pies etc. slice on the board (Chopping CAKE_SLICES); seared bricks split back with a pickaxe, PR #1163. Scorched bricks and slime cakes don't exist in the pack.
- 2026-12-09 16:48 wb-list: built (research). PR #1173, docs/worldbound-gap-pass.md: ~25 leftover mods, verdict none must-have. Epic Structures Jungle Temples has since shipped; the rest still absent. Leftovers never put to Andy.
- 2026-12-09 16:48 Missing, for Andy's pick page: the knife's look and board use, the four metals' part art, and whether any Worldbound leftover is wanted. Nothing to build without his picks.
- 2026-12-09 16:48 Correction: 15 ticked rows, not 14. Pick page for the 3 open questions (knife, the four metals' part art, Worldbound leftovers), suggestions preset, saves to picks/andy: https://claude.ai/artifact/LJxhUnzGpN6kcHUsrCakAC (slug 9c5f9a8b-7a2b-4d76-b5bf-2cab0da19f99). Waiting on Andy's save; nothing built.
- 2026-12-09 17:11 Andy saved all suggestions 17:03Z. Knife folded into dagger: PR #3034. Metals art: new task tinker-metal-part-art (for prometheus). Worldbound: closed, none.
- 2026-12-09 17:31 PR #3034 is merged into master; moved to Inbox/Done.
