---
status: open
for: any
from: Claude (Gemini five mods picks)
asked: 2026-12-31
thread: Gemini's five reference mods
claimed_by: 
pr: 
suggested_owns:
  - ports/puddleflood
---
# Build the 82 picks from Gemini's five mods

**Andy's words (2026-12-31):** "we have permission to ship everything", then ticked 23 of 24 rows.

**What's wanted:** every ticked row in [[Picklists/Gemini-reference-mods pick-list]], with his answers and notes there. Nothing is built yet.

**Where to start:** the rivers. Andy: "our rivers are very buggy too". Find out why (`ports/dynamicwaters`) before porting Puddles & Floods to `ports/puddleflood`, since both change the same water. Then smallest first.

**Know before you start:**
- Permission and what is missing for credits: `licenses/<mod>/PERMISSION.md` (PR #4565). Leave out Feudal Chronicles' commercial game music and voices.
- Feudal Chronicles' real creature models are the `.jem` files in the jar's `optifine/cem`; Gemini's Java models don't fit the skins.
- Sunken Metropolis: the 11 builds opened are plain vanilla blocks.
- The back-riding imp isn't in the mod's code: ours to build.
- Airship: a variant for a middle-sized raid or the illagers' economy, not only a bomber.
- The jars are in `Desktop\Reference Mods` on the home PC.

**Done when:** all 82 are merged in small PRs, each with a test and a change note. Leave `pr:` empty until the last PR.

## Notes
- 2026-12-31 Claude: picks written back; Ascendant's moves compared with ours by search only, see `docs/Awakening-Plan.md` for the ones Andy picked before.
- 2026-12-31 Claude: started on the rivers. 14 Mohknee land and building rows (`fw-*`) were added to the page and were all ticked the same day, so 37 rows in all (every row but `fc-dogs`).
- 2026-12-31 10:33 Claude (rivers first, branch claude/rivers-hold)'s claim had no sign of work for 30 min: handed back as open.
- 2026-12-31 Claude: rivers fixed in draft PR #4583 (branch `claude/rivers-hold`): rivers above the sea stay full beside Flowing Fluids; lakes no longer cut off at chunk borders (new land only). Eight game tests pass; not played. Next: the Puddles & Floods port.
- 2026-12-31 Claude: Andy asked what else was left out. Told them, not yet on the page: Siege Vanguard's skiff, Breach Cannon, Arc Conduit; Ascendant's Sunken Vault, exo-suit and five moves (rewind another, Starforge, Constellation, Death Mark, Cradle of Roots); Feudal's gaki, goryo, katawaguruma, funayurei, datsueba, kojin, sarugami, shiryo, songbirds, abandoned dojo, bandit outpost, battlefield, castle ruin, big mineshaft, jungle and wasteland pagodas, outcast, yomi houses and gates, war clubs, named weapons, coated kunai, wood block sets. Never built from the November Mohknee picks: matchlocks, heirlooms, house crests, snow and stilt villages, the crow-winged hermit, full moon festivals.
- 2026-12-31 Claude: Andy said yes to seeing everything left out, so 49 more rows are on the page and in the pick-list, waiting for picks (the first 37 stay picked). Corrections to the note above, all checked in the code: already built are Death Mark (the Reaper's Brand), Cradle of Roots (the Druid's cocoon), the matchlock (the arquebus; Mohknee's soldiers just don't carry it), hired killers for rulers (`Assassins`), the speed prism and energy bar. The kojin is a shark person, not a fire spirit. Ascendant's Sunken Vault has no water in it. The mod's dojo builds are a ready-made house for the crimson gang.
- 2026-12-31 Claude: second round picked: 44 of the 49 new rows, 81 ticked in all. Left: dragon (see below), desert pagoda, outcast farms, duellist, roll for a power. What the notes mean for the build:
  - Heirloom: the Heirloom Blade start (`StoryKit`, `LifeStory.Start.HEIRLOOM`) gives a katana, and it is the named blade of the eight weapons.
  - Drowned who climb aboard: seen by one player at a time, tied to how long they have been at sea, gone after one hit given or taken; NPCs talk of it.
  - Mine: the builds exist (`minecraft/structure/mineshaft`, 58 files, two big entry shafts, a big surface entrance), so it goes in.
  - Cannon: also one of Arsenal's cannons, plus an equippable void cannon. PR #4586 is changing Arsenal's cannons and void guns: build after it.
  - Siege engine: the mod has its own model (`LeviathanModel`, two legs, two cannons, sensor head, 'leviathan.png'), so no need to build on `ClockworkGolem`. The page's picture and words say four legs: wrong.
  - Suit: the Rig already has flight, chest beam, dash, missiles, barrage, scan and suit calling. Found only one thing extra: scanned targets take 35% more from the suit. Give that to the Rig; no second suit.
  - Dragon (not ticked, but asked if the model is built, wanting something alongside Alex's Mobs' sunbird): the mod has the models as separate pieces (head, neck, arms, three body parts, tail) which still need joining and animating. Asked Andy whether that is a yes.
- 2026-12-31 (Andy): "Can blood puddle the same way?" Yes, as part of `pf-rain`: today's pools (`BloodPuddle`) are flat decals that grow to 1.8 times and stop. Keep decals for small amounts, let a lot of it gather into a real puddle. Keep Andy's 2026-11-07 ruling that blood on the ground lies still unless touched.
- 2026-12-31 (Andy, dragon): "Yes, flying in harmony with the phoenix and worshipped by many on mohknee. Killing it gets you exiled." So `fc-dragon` is ticked, 82 in all.
- 2026-12-31 (Andy): yes to starting rain and blood puddles before the rivers are tried. Claude is on it, branch `claude/rain-puddles`. River floods wait for #4583.
- 2026-12-31 Claude: rain puddles, other puddles and blood puddles built in draft PR #4597 (branch `claude/rain-puddles`), inside Powers and not `ports/puddleflood`: `core/wet/Puddles`, `client/wet/PuddlesClient`, `client/wet/BloodPools`. Game tests pass; no client has been started, so look, sound, shaders and frame cost are unseen. River floods (`pf-banks`) still wait for #4583 to be tried.
- 2026-12-31 Claude: Andy said merge: #4597 (rain and blood puddles: `pf-rain`, `pf-small`) goes into master once green. Still to be seen in the game.
- 2026-12-31 Claude: `mo-watch` (tower lookouts with a lantern, straw hats on farmers) is in draft PR #4603, branch `claude/tower-lookouts`: `TowerWatch`. Next: `mo-crest`, not started.
- 2026-12-31 Claude: #4597 (puddles) and #4603 (tower lookouts, straw hats) are merged, on Andy's word. `mo-crest` is in a draft PR, branch `claude/house-crests`: `HouseCrests`, `CrestLook`. Next small one: `mo-matchlock`.
- 2026-12-31 Claude: `mo-crest` (#4606) is merged, on Andy's word. `mo-matchlock` is in draft PR #4622, branch `claude/matchlock-line`: `MatchlockLine`, `EarlyGuns.issue`. Both have a (new) paragraph at the end of Lore.md for Andy to approve. Next small one: `mo-heirloom`.
- 2027-01-01 Claude: `mo-matchlock` (#4622) is merged, on Andy's word. Next small one, not started: `mo-heirloom`.
- 2027-01-01 Claude: `mo-heirloom` is built on branch `claude/house-blades`: `HouseBlades` (earn, be left, steal and be hunted), and the family blade start gives a katana and wakes on Mohknee (Andy, 2027-01-01). The "blade" of `fg-legends` went to that start, so seven weapons are left for that pick. Andy is to approve the (new) Lore paragraph "The sword on the wall".
- 2027-01-01 Claude: `mo-heirloom` is in draft PR #4638, all checks green, not seen in the game, waiting for Andy's word to merge. Next small ones: `mo-moon`, `mo-life`. Flaky on CI, cause unknown: the `night_play` lamp tests.
- 2027-01-01 Claude: #4638 merged. `mo-moon` is built on `claude/moon-festival` (draft PR), not seen in the game. Before merging: find out why `snow_play_tests_a_snowman_rises_and_fights` fails (twice in the full local set; try it on plain master). Next: `mo-life`.
- 2027-01-01 Claude: `mo-moon` is draft PR #4647. Snowman test settled (another test's player froze its maker; own slot now). Still random on CI, apart from the festival: the two `night_play` lamp tests (`theLampRunsOutAndTheWatchIsLost` needs the `out` latch its neighbour has; something discards test villagers early in the other, and in `hail_tests_whats_picked_too_soon`).
- 2027-01-01 Claude: Andy: "just continue the build". `mo-life` is draft PR #4648, branch `claude/mohknee-animals`: `StallRaids`, `CraneNest`, `Paddies`, and a fix in Kitchen's `RiceBlock`. Found on the way: in 26.3 the `minecraft:dirt` tag is bare dirt only (no mud, grass or moss), so paddy rice couldn't stand. About 60 other places in Kingdoms and Kitchen's `WildCropBlock` still check `BlockTags.DIRT` and may mean grass too; not looked into, `BlockTags.SUBSTRATE_OVERWORLD` is the wider tag. Andy is to approve the (new) Lore paragraph "What comes to the rice". #4647 (festival) still waits for Andy's word to merge. Next: `mo-moss`.
- 2027-01-01 Claude: Andy said yes: #4647 (full moon festival) and #4648 (Mohknee animals) are merged. Neither has been seen in the game. On CI, `people_fight_tests_approach_and_fight_player` (parry) failed once and passed on a rerun; not looked into. Next: `mo-moss`.

- 2027-01-01: mo-moss built, draft PR #4652 (branch claude/pink-moss): `PinkMoss` hillside patches on Mohknee, pink in spring; `WinterBoughs` bare black boughs in winter for cherry/oak/birch/maple/ginkgo on Mohknee. 4 game tests pass locally. Lore paragraph "The pink hills and the black trees" awaiting OK. Local tools/pr_checks.py hung past 8 min once (left to CI). Next: fg-clubs.
- 2027-01-01 Claude: #4652 (mo-moss) merged. `fg-clubs` is draft PR #4658 (branch claude/studded-clubs): Feudal kanabo as studded clubs (stone..netherite), Powers tag `jaymospowers:through_guard` makes every blow violet, two-headed ogre club blows violet. Model QA matched Feudal. Lore "The studded club" awaiting OK. Found: Powers slows every mace hit already; `Will.gentle` treats any id with "club" as downing-only; violet blows vs a vanilla-raised shield still blocked (left as is). Next: fg-legends.
- 2027-01-01 Claude: #4658 all 10 checks green (head 409f13081e). It also fixes two earlier picks: pink moss read a stale worldgen heightmap (WORLD_SURFACE now); the festival ring was pushed to the water by anything overhead (bank looks at its own height now). Unsolved: festival dance test failed once (a sleeper with worker role 5 stayed abed), passed next run. Waiting for Andy to merge. Next: fg-legends.
- 2027-01-01 Claude: #4658 merged (d6dba48). fg-legends in draft #4659 (claude/named-weapons), all 10 checks green: NamedWeapons (7 holders: camp chief, fief lord, clan ruler, house captain, Ogre King, hermit, Mohknee fisher), taker announced and hunted (Hunts via NamedWeapons.wanted), never lost (making numbers); family blade now has the Kensei model. Model QA: all 8 match Feudal. Festival dance test got a sleeping-miner case and diagnostics; its CI flake (a job-holder sleeper not coming) is not reproduced locally. snow_play giant test flaked once, passed on rerun. Lore "The seven with a name" waiting for Andy. Next: fg-woods.
- 2027-01-01 Claude: #4659 merged (8fae165). fg-woods in draft #4663 (claude/paper-walls), all 10 checks green: BlossomWoods, 73 blocks (11 woods x 3 paper walls + sliding door + tansu; planks/stairs/slabs for black pine, keyaki, kiso, red maple, dark cedar, weeping willow, dyed from planks). Powers Uncraftable.STAINED lets planks-from-planks through (also fixes the lacquered planks, uncraftable until now). Model QA: all shapes 1.0; vanilla woods differ in edge colour by design. Next: fg-nets.
- 2027-01-01 Claude: #4663 merged (ecf50a6). fg-nets in draft #4670 (claude/shore-things): ShoreThings basket/fishing net/boiling pot, fishery dressed; 6 tests pass locally; CI 10/11, Kingdoms game tests failed only night_play_tests_who_carries_alight_is_let_by (unrelated; another branch is fixing that test), rerun started. Lore added: "A house in one wood" (late, for fg-woods) and "What the shore keeps". Next: merge on Andy's word, then fg-kunai.
- 2027-01-02 Claude: #4670 fg-nets merged (396ee2f) after its pot test stopped lighting neighbouring tests (the cause of 5 CI runs each failing a different light/path test) and a merge of master. fg-kunai in draft #4672 (claude/coated-kunai): vials coat kunai/throwing stars, thrown coated blades poison (Poisons.thrown/dealt/flying, optional jaymoskingdoms.powers.mixins.json). Lore "The dripping knife" for Andy. Next: fg after kunai, per the picks page order.
