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
