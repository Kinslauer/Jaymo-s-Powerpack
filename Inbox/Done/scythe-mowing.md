---
status: done
for: any
from: Claude (Show the kanban board thread)
asked: 2026-12-09
claimed_by: claude-scythe-mowing
pr: 3032
---

# Scythe: mowing, the draw cut, Swathe and its own forms

**Andy's words:** "every weapon needs a reason to use it and we should add a scythe." Picks saved 2026-12-09 on
https://claude.ai/artifact/2shraK6oKpKiMxpbcFhhGb (Scythe Picks).

**What's wanted:** the scythes we already have get one job nobody else has: the more foes one swing catches, the harder
it cuts. No new scythe item.

**Andy's picks:**
1. Rework the scythes we have (no new item).
2. Mowing plus the draw cut: +20% to each foe for every foe past the first, up to +60% at 4. The two flat cuts push foes
   half a block the way the blade moves; the 360° whirl throws everyone out.
3. Clumsy alone: one foe takes 0.85x. A tooltip line says so.
4. Swathe I-III enchantment (not "Reach"): +20° a level on the flat cuts, 207°/227°/247°. Rare, scythes only.
5. Weapon Forms: **a scythe family of its own** (not the spear family). Bigger job: plan its moves (e.g. a low cut that
   trips everyone in the arc) and ask Andy the open questions on a pick page before building that part.
6. All scythes mow: the six war scythes, the farm scythe, the Hornscythe and the Soul Scythe.
7. Poor realms' levy: about 1 guard in 4 carries a war scythe instead of a spear, and a surrounded guard mows.
8. The rest of the video (dagger with Pressure, thorn hook, fletching arrows, mob magic): a separate pick list after
   this, plus a check of every weapon's niche. Not part of this build.

**Where to start:** docs/Scythe-Plan.md on branch `worktree-scythe-plan` (the full plan; bring it into your PR).
Mowing: a combat/Mowing class + a mixin on Better Combat's server attack handler; draw cut uses SwingCuts; Swathe = an
enchantment file + one line in TwoHandedSweepMixin; levy = GuardKit.weapon + Mowing in Kingdoms' fighting AI; forms =
a ScytheForms beside SpearForms.

**Lore:** "The levy's scythe" in Lore.md; Andy approved it on the pick page.

## Notes
- 2026-12-09 16:51 PR #3032: Mowing, draw cut, Swathe. Levy + own forms family wait on a question page; second PR after.
- 2026-12-09 16:52 Questions for the levy, own forms family and Swathe source: https://claude.ai/artifact/XySJXjWtWuN139BW9q9pwV (Scythe Forms Questions). Second PR after Andy saves.
- 2026-12-09 17:06 Second build pushed to PR #3032 (d5b4100f8): levy scythes (1 in 4 militia, villages + non-iron-rich realms), NPCs mow (Kingdoms ScytheMowing), scythe forms family (Leg Reap, Mower's Walk, Neck Hook, The Last Sheaf) taught by levy sergeants; Last Sheaf after all three at rank 2. Builds pass; not played.
- 2026-12-09 17:13 PR #3032 is merged into master; moved to Inbox/Done.
