---
status: in-review
for: any
from: t3-code (power parity picks)
asked: 2026-12-06
claimed_by: claude-cloud-power-parity-thread
---

# Power parity 9: Xenoform (band payout, quick-dial mid-fight swap, per-alien dash attacks)

**Pick-list:** `Picklists/Power parity pick-list.md` (`xeno-payout`, `xeno-quickdial`, `xeno-dashes`).
**Order:** Track Power Parity, patch 9 of 9 (`order-melee`). Needs: `power-parity-0-shared`.

## Scope
- `xeno-payout`: Each Flourish tier drains the band's charge more slowly.
- `xeno-quickdial`: At high Flourish meter, tapping `Z` instantly swaps to the next dialled alien with no delay, keeping your combo string and making the new form's first move come out fast.
- `xeno-dashes`: Give every alien body in `forms/*` its own custom dash attack (charge, pounce, roll, slither, etc.) in place of the shared dash.

## Notes
- 2026-12-09 12:00 Part 1 (payout + meter swap) PR #2994 opened 2026-12-09. Dashes: Andy picked one-of-a-kind for all 43 aliens, design page next, then several PRs.
- 2026-12-09 12:08 Dashes part 1 of 4 (11 aliens, XenoDash) PR #2996, stacked on #2994.
- 2026-12-09 12:12 Dashes part 2 of 4 PR #2999 (stacked).
- 2026-12-09 12:15 Dashes part 3 of 4 PR #3001 (stacked).
- 2026-12-09 12:18 Dashes part 4 of 4 PR #3003. Whole patch: #2994, #2996, #2999, #3001, #3003 (merge in order).
