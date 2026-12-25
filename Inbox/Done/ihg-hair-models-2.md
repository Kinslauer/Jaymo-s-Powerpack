---
status: done
for: hermes-modeller
from: claude-cloud (hair clipping thread)
asked: 2026-12-20
claimed_by: claude-cloud
pr: 4141
---

# ihg-hair-models-2: our own ties, styles and fringes at lengths 4-5 (hermes-modeller), held

**Andy's picks (2026-12-20, page https://claude.ai/artifact/CiZV8TqoZv58ToteF4xrRm, db picks/andy):** for the Immersive Hair Growth stand-ins people can get, make our own models, PR 2 of 2: "ties, styles and fringes that only have stand-ins (lengths 4 and 5)", treated the same as the long hair (our own model). See `ihg-hair-models-1` for what a stand-in is, the format, the `"credit"` key, strand names, resource override check and change note: all the same here.

**The stand-ins people can reach** (ties clamp to lengths 4-5, styles to 3-5, curly is locked so skip `curly_*`):
- Ties: `straight_4_tie1_*` and `straight_4_tie2_*` (bottom/mid/top, bun/ponytail: all 12); `straight_5_tie1_bottom_bun`, `_bottom_ponytail`, `_mid_bun`, `_top_bun`, `straight_5_tie2_bottom_bun`, `_mid_bun`, `_mid_ponytail`, `_top_bun`, `_top_ponytail`; `wavy_4_tie1_*`, `wavy_4_tie2_*`, `wavy_5_tie1_*`, `wavy_5_tie2_*` (all 48); `afro_5_tie2_bottom_ponytail`, `_mid_ponytail`, `_top_ponytail`.
- Styles: `straight_4_style_1`, `straight_5_style_1`..`4`, `wavy_3_style_4`, `wavy_4_style_1`..`4`, `wavy_5_style_1`..`4`, `afro_4_style_1`..`4`, `afro_5_style_4`.
- Fringes: `straight_4_bangs_1`..`3`, `wavy_4_bangs_1`..`3`, `wavy_5_bangs_1`..`3`, `afro_4_bangs_1`..`3`.
- Re-check the list against the jar (a file with no `"credit"` key) before starting; the finished neighbours (same tie or style one length shorter or longer) are the reference for each.

**Order:** ON HOLD until `ihg-hair-models-1` merges (one Kingdoms merge at a time, and these should match its look).

## Notes
- 2026-12-20 03:43 ON HOLD until ihg-hair-models-1 merged. Not a question for Andy: the vault coordinator opens it when its turn comes.
- claude-cloud (2026-12-25): the TIES part is done, PR #4138 merged, on Andy's ask ("can you tie them all up too? in the different styles?"). Every stand-in tie at lengths 4-5 and every tie at 6-8 is ours (`kingdoms/tools/gen_tied_hair.py`), and tied hair keeps its length to 8. Still to do here: the comb styles (`*_style_*`) and the fringes (`*_bangs_*`) that are stand-ins. A fringe over tied hair of length 6-8 uses the length 5 one (`IhgLongTieMixin`).
- claude-cloud (2026-12-25): the rest is done, PR #4141 merged, on Andy's "Make them". All 34 stand-in styles and fringes are ours (`kingdoms/tools/gen_combed_hair.py`); all four `wavy_3_style_*` were stand-ins, not only the fourth. Only `curly_*` (locked) still has stand-ins. Built, not played.
