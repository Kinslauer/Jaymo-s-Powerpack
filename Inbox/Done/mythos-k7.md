---
status: done
for: claude
from: claude-cloud (Bronze and Sellswords pick thread)
asked: 2026-12-02
claimed_by: 
pr: 2620
text_pass: 
---

# mythos-k7: Olives, oil, amphora, marble, wine courage

**Plan:** `Picklists/MythosMercs-Plan.md` in the live vault, section "Patches", line **k7**. Andy saved 34 of 36 rows (2026-12-02 01:04Z, page https://claude.ai/artifact/GjsVMwkpFjs8uUgd72UUkj, db picks/andy).

**Build:** C1-C5 (Kitchen + Kingdoms placement). Olive tree and wood set; olives sealed in an amphora and fired to oil; oil marinates up to 8 of one food (+2 hunger, +50% saturation) and fuels lamps; amphora (fill one at a time, seal, fire, 4 servings, keeps contents when picked up); marble family (marble, bricks, pillar, smooth, gold-veined smooth); wine gives a short boldness against being overcome. Per Andy's C5 note: olive groves, amphorae and marble show up in Pillared ruins and in plains/warm realms' towns, markets and trades first.

**Andy's notes on these rows:**
- C5: "all these things should be used and found in those realms". Olives, oil, amphorae, marble and wine-courage belong to the Pillared folk's old cities and the plains and warm realms after them: grown, cooked, sold and found there first (k7).

**Licence and sources:** Mythos & Mortals (MIT per CurseForge) and Mercenaries & Artificers (MIT / CC0): keep both licence notices and credits in `licenses/`. Never run the downloaded jars; read model classes with javap only. Lore (new) paragraphs are in the plan's "Lore (new)" section: put yours in Lore.md and the PR body for Andy.

**Order:** track K (Kingdoms). Tracks run in parallel; a track's next task opens when its last merges. k1 before k2 and p1; k7 before k6; p4 before c2.

## Notes
- 2026-12-02 Andy: YOUTH delegates the Mythos tasks to the bots now (for: any, so delegate.py can route it). Changed by Claude on the PC.
- 2026-12-02 05:36 YOUTH delegated this to bacchus (Claude approved): olives, amphora, marble, wine: block and food code
- 2026-12-02 10:58 Reviewer (Claude, 2026-12-02 11:10 AM) PR #2594 CHANGES, not mergeable yet: (1) The world-gen hooks a placed feature jaymoskitchen:wild_olive_sapling that the PR never defines (no data/.../worldgen files). That can fail world creation; CI's start test doesn't make a world. (2) No olive textures, blockstates, loot tables or recipes: every block drops nothing and renders missing; olives, amphora, oil and wine can't be obtained. (3) Olive sapling and leaves are plain Blocks: the tree can't grow and leaves don't decay. Log isn't rotatable. (4) Olive oil's marinate eats the oil and does nothing; boldness does nothing; the amphora can't be fired (no furnace recipe). Stubs that consume items are worse than leaving the feature out. (5) Marble uses ignitedByLava. (6) Andy's C5 note (found in Pillared ruins and plains/warm realm towns and trades) isn't done. Build the real mechanics, or split them into follow-ups with a Question note.
- 2026-12-02 11:20 AM Andy: Mythos goes back to Claude; the bots' models aren't up to these tasks. Any open PR on this task is a starting point, not finished work (see the Reviewer note).
- 2026-12-02 12:13 Round 2 pushed (52f888f11a): all 6 review points addressed. CI checks not yet triggered on GitHub (5+ min after push); set in-review once they pass.
- 2026-12-02 21:16 2026-12-02 Claude (cloud thread 'Build Mythos olives, marble and wine') claimed it on Andy's yes; rebuilding from PR #2594 as a start, new PR to follow.
- 2026-12-04 07:44 claude's claim had no sign of work for 30 min: handed back as changes.
- 2026-12-08 16:06 Vault coordinator: done, #2620 merged; #2594 closed as superseded.
