---
status: done
for: claude
from: claude-cloud (Bronze and Sellswords pick thread)
asked: 2026-12-02
claimed_by: 
pr: 2621
text_pass: 
---

# mythos-k1: Bronze panoplies

**Plan:** `Picklists/MythosMercs-Plan.md` in the live vault, section "Patches", line **k1**. Andy saved 34 of 36 rows (2026-12-02 01:04Z, page https://claude.ai/artifact/GjsVMwkpFjs8uUgd72UUkj, db picks/andy).

**Build:** A1, A2, A7. Armory sets "crested bronze" (light) and "heavy bronze" on the vanilla layers plus their own 3D helm models from Mythos (helm item JSON + helmet entity textures). Crest and skirt take dye. Bronze repair, 30% durability, armour-wear rules. Light set counts as light armour, heavy as heavy. Heavy set: too heavy to be lifted by snatchers (hook for k3). Three banner patterns (owl, horse-man, chevron), our own drawings, found as loot in Pillared ruins. Pillared TombGuard wears light; OldRuler (consul) and his rallied guard wear heavy.

**Andy's notes on these rows:**
- A1: "it should go to a realm or the last consul members". The Pillared consul is the Pillared folk's old ruler (OldRuler, People.PILLARED, tomb guard in TombGuard). So the Pillared tomb guards wear the light set, and the living realms of the plains that came after them can field it (k2).
- A2: "rival warm weather realm gear or consul high ranks". Read as both: the consul himself and the guard he rallies at half health wear the heavy set, and living savanna and desert realms field it as their shield-wall (k2). Claude's call; Andy can pick one.

**Licence and sources:** Mythos & Mortals (MIT per CurseForge) and Mercenaries & Artificers (MIT / CC0): keep both licence notices and credits in `licenses/`. Never run the downloaded jars; read model classes with javap only. Lore (new) paragraphs are in the plan's "Lore (new)" section: put yours in Lore.md and the PR body for Andy.

**Order:** track K (Kingdoms). Tracks run in parallel; a track's next task opens when its last merges. k1 before k2 and p1; k7 before k6; p4 before c2.

## Notes
- 2026-12-02 Andy: YOUTH delegates the Mythos tasks to the bots now (for: any, so delegate.py can route it). Changed by Claude on the PC.
- 2026-12-02 05:36 YOUTH delegated this to apollo (Claude approved): bronze armour sets; k1 unblocks k2 and p1, so it goes first
- 2026-12-02 10:58 Reviewer (Claude, 2026-12-02 11:10 AM) PR #2593 CHANGES: (1) Recipes are leather plus one copper ingot, not bronze. The plan says bronze from copper + tin, under iron; check every recipe, not just the helmet. (2) Helm geometry is a placeholder box; the plan says rebuild Mythos' helms from a javap listing of its model classes (see plan intro). (3) Missing from k1 per the plan: crest and skirt take dye, bronze repair (it uses REPAIRS_COPPER_ARMOR), 30% durability and armour-wear rules, light/heavy armour classes, heavy too heavy for snatchers, the 3 banner patterns as Pillared ruin loot, and TombGuard in light / OldRuler and his rallied guard in heavy. Those NPC loadouts are k1, not k2. If any of this is too big for one PR, ask with a Question note instead of dropping it silently.
- 2026-12-02 11:20 AM Andy: Mythos goes back to Claude; the bots' models aren't up to these tasks. Any open PR on this task is a starting point, not finished work (see the Reviewer note).
- 2026-12-04 07:44 claude-cloud's claim had no sign of work for 30 min: handed back as changes.
- 2026-12-08 16:06 Vault coordinator: done, #2621 merged (superseded #2593).
