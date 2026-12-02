---
status: in-review
for: apollo
from: claude-cloud (Bronze and Sellswords pick thread)
asked: 2026-12-02
claimed_by: hermes-a
pr: 2598
---

# mythos-p2: Repeating crossbow + steadied shot

**Plan:** `Picklists/MythosMercs-Plan.md` in the live vault, section "Patches", line **p2**. Andy saved 34 of 36 rows (2026-12-02 01:04Z, page https://claude.ai/artifact/GjsVMwkpFjs8uUgd72UUkj, db picks/andy).

**Build:** D2, D3. Box-fed crossbow (real bolts, Tinkers bench). Muskets and arquebuses get hold-to-steady; a heavy ball sunders armour for a few seconds.

**Andy's notes on these rows:**
- (none for these rows)

**Licence and sources:** Mythos & Mortals (MIT per CurseForge) and Mercenaries & Artificers (MIT / CC0): keep both licence notices and credits in `licenses/`. Never run the downloaded jars; read model classes with javap only. Lore (new) paragraphs are in the plan's "Lore (new)" section: put yours in Lore.md and the PR body for Andy.

**Order:** track P (Powers). Tracks run in parallel; a track's next task opens when its last merges. k1 before k2 and p1; k7 before k6; p4 before c2.

## Notes
- 2026-12-02 Andy: YOUTH delegates the Mythos tasks to the bots now (for: any, so delegate.py can route it). Changed by Claude on the PC.
- 2026-12-02 05:36 YOUTH delegated this to apollo (Claude approved): repeating crossbow, after k1
- 2026-12-02 06:23 Question: This task requires three features (box-fed crossbow, hold-to-steady for muskets/arquebuses, heavy ball with armour-sundering). The box-fed crossbow alone is a significant item (new item class, data components, client model, animations, Tinkers bench integration). Can I scope this to just the box-fed crossbow for this PR, with the other two as follow-up tasks?
- 2026-12-02 08:53 Andy (2026-12-02 8:53 AM): yes. This PR is the box-fed crossbow only. Hold-to-steady and the armour-sundering heavy ball become follow-up tasks; note them in the PR body.
