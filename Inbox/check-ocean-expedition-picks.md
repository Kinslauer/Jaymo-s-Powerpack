---
status: blocked
for: any
from: Claude (Show the kanban board thread)
asked: 2026-12-09
claimed_by: claude-nk2bhr
pr: 
---

# Check the Ocean expedition picks: build what's missing

**Andy's words:** on the Leftover Plans page (2026-12-09, https://claude.ai/artifact/M9s3qotc87Uq7Bz5cLzPrF): "Check row by row".

**What's wanted:** `Picklists/Ocean expedition pick-list.md` (2026-11-08) had rows ticked, but no PR or MODLOG entry carries its name, so some
rows may have been built under other names and some not at all. Go through every ticked row against the code, the
codemap, the MODLOGs and merged PRs (search by every likely name, per CLAUDE.md's "Never claim something is missing
without searching"). Write the result into this task's Notes, one line per row: built (with the PR or class) or missing.

**Then:** for the missing rows, ask Andy the open choices on one pick page (his format: a saved page with a Save button,
suggestions preset) before anything is built. Don't build from this task directly.

## Notes
- 2026-12-09 16:44 Audit (Claude, 2026-12-09): every ticked row was built in PR #1386 'The open sea: a higher wavy sea, islands, sea life far out, more ships' (merged 2026-11-13; commits titled 'Ocean rows', so no PR carries the pick-list's name). Decisions.md 2026-11-12/13 records it. Checked each class below is still on master.
- 2026-12-09 16:45 oc-dial Turn the water up: BUILT. #1386 moved the continent offset, then Andy chose 'Higher sea only' (offset back to -0.06). Superseded 2026-11-15 by continental world gen (f0394db039: continents/shape, wide oceans, land lifted with the sea), now Mohknee's lerp in overworld/continents.json.
- 2026-12-09 16:45 oc-sealevel A higher, wavy sea: BUILT. seas/HighSea + HighSeaLevelMixin (sea +8 in new worlds, marker file), HighSeaStructureMixin, client/SeaSwell (drawn swell; blocks stay flat). Note: Living Horizons (#2554) also draws ocean swells, so two wave layers may show at once (not seen in game).
- 2026-12-09 16:45 oc-sealife Life in the deep: BUILT, then partly undone by Andy. #1386 thinned shore spawns (SeaLifeSpawnMixin); Andy 2026-11-26 had the shore thinning removed (#2247). Open sea keeps higher caps 8/16 (SeaLife.openSea, SeaCapsMixin, #1793).
- 2026-12-09 16:46 oc-reward Something worth sailing for: BUILT. FishCatch.deeper/depth (heavier fish in deep water, Powers), sunken shipwrecks only out at sea (shipwreck.json as jaymoskingdoms:island, far 0.25), white whale only far out (GreatWhale WHITE_FAR), uncharted caches on islands, the thing under the wreck (commit 0e24e6ff17, own model in #1502).
- 2026-12-09 16:46 oc-islands Tideborn islands: BUILT. isle_village (IslandStructure) is always a Tideborn haven (Havens line 123), docks via HavenGrowth; plus Mohknee crossing isle villages and Tidal Towns rafts as Tideborn havens (village mods 7, commit 915f73e92b). Gap: no ferry or passage that takes you to a Tideborn island; you sail there yourself.
- 2026-12-09 16:46 oc-island-content Island content split: BUILT. Offshore.island + IslandStructure: beached wrecks, MVS diorite tower (sea hermit, Hermits.SEA) and prismarine houses island-only; caches on islands. Tide shrine already sits in ocean biomes. Court wizards stay at court (not an island thing).
- 2026-12-09 16:46 oc-bigships Bigger ships (Andy: more blueprints): BUILT. ShipKits cog/frigate/fishing smack/galley kits, ShipPlans.charted (Jaki's five ships, sold at sea); later Shipyards whaleship (#1603) and man-of-war (#1605).
- 2026-12-09 16:47 oc-ships More ships that sail themselves: BUILT. Fishers (fishing smacks), SeaTrade (hail with a goat horn, trade aboard), SeaPassers rovers/merchantmen met at sea (#1793), pillager long ships (PillagerShips), war fleets (#1605). Gap: the galley exists only as a player kit; no NPC crew sails one.
- 2026-12-09 16:47 Result: no row is missing. Two small gaps (ferry to Tideborn islands, NPC galleys) and the double-swell question go on a pick page for Andy.
- 2026-12-09 16:49 Question: pick page for the two gaps (ferry to Tideborn islands, NPC galleys) and the double-swell check: https://claude.ai/artifact/SuHDU3yCUAuRgJy9HhgZ4J (db picks/andy). Nothing is built until Andy saves picks.
- 2026-12-09 16:59 Andy's picks (16:57Z): isl_ferry (boatman + chart), sh_galley (pirates and navies, warm seas), swell = check on the Deck first. Build questions: https://claude.ai/artifact/NZk5NqncRW3oUV6A3UG7cY (db picks/andy).
- 2026-12-09 17:08 Andy answered all 9 build questions (17:07Z). Build handed on as Inbox task build-island-boats-galleys. This audit task is done.
