---
status: done
for: claude
from: andy
asked: 2026-11-29
claimed_by: claude-pc
pr: 2401
---
# A vaporized ruler leaves their ash in an urn

Follow-up to [[gore-6-ash-unmaking]] (PR #2400). Andy (2026-11-29), asked what's left of a royal the ash kill takes:
"Ash in an urn" (recovered as usual).

**Now:** `Vaporize` skips rulers (`RoyalRemains#ruler`): they die as before and `RoyalRemains` brings the body home.

**Wanted:** a ruler is vaporized like anyone else and leaves an urn of their ash where they fell (an item or block;
Kingdoms already has a `soul_urn` in `Vessel`, check whether it fits). `RoyalRemains` fetches the urn as it fetches a
body, the cleric says the rites over it and `Bearers.entrustRoyal` buries it. Then take the ruler skip out of
`Vaporize#takes`.

## Notes
- 2026-11-29 19:51 PR #2401 is merged into master; moved to Inbox/Done.
