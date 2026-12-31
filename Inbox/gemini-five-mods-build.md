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
# Build the 23 picks from Gemini's five mods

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

**Done when:** all 23 are merged in small PRs, each with a test and a change note. Leave `pr:` empty until the last PR.

## Notes
- 2026-12-31 Claude: picks written back; Ascendant's moves compared with ours by search only, see `docs/Awakening-Plan.md` for the ones Andy picked before.
- 2026-12-31 Claude: started on the rivers. 14 Mohknee land and building rows (`fw-*`) were added to the page and were all ticked the same day, so 37 rows in all (every row but `fc-dogs`).
- 2026-12-31 10:33 Claude (rivers first, branch claude/rivers-hold)'s claim had no sign of work for 30 min: handed back as open.
- 2026-12-31 Claude: rivers fixed in draft PR #4583 (branch `claude/rivers-hold`): rivers above the sea stay full beside Flowing Fluids; lakes no longer cut off at chunk borders (new land only). Eight game tests pass; not played. Next: the Puddles & Floods port.
- 2026-12-31 Claude: Andy asked what else was left out. Told them, not yet on the page: Siege Vanguard's skiff, Breach Cannon, Arc Conduit; Ascendant's Sunken Vault, exo-suit and five moves (rewind another, Starforge, Constellation, Death Mark, Cradle of Roots); Feudal's gaki, goryo, katawaguruma, funayurei, datsueba, kojin, sarugami, shiryo, songbirds, abandoned dojo, bandit outpost, battlefield, castle ruin, big mineshaft, jungle and wasteland pagodas, outcast, yomi houses and gates, war clubs, named weapons, coated kunai, wood block sets. Never built from the November Mohknee picks: matchlocks, heirlooms, house crests, snow and stilt villages, the crow-winged hermit, full moon festivals.
- 2026-12-31 Claude: Andy said yes to seeing everything left out, so 49 more rows are on the page and in the pick-list, waiting for picks (the first 37 stay picked). Corrections to the note above, all checked in the code: already built are Death Mark (the Reaper's Brand), Cradle of Roots (the Druid's cocoon), the matchlock (the arquebus; Mohknee's soldiers just don't carry it), hired killers for rulers (`Assassins`), the speed prism and energy bar. The kojin is a shark person, not a fire spirit. Ascendant's Sunken Vault has no water in it. The mod's dojo builds are a ready-made house for the crimson gang.
