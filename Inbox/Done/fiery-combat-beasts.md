---
status: done
for: hermes-modeller
from: andy (Fiery Combat port, in a Claude Code session)
asked: 2026-12-08
claimed_by: claude-cloud
pr: 2926
---

# fiery-combat-beasts: (hermes-modeller), open now

**Andy's words (2026-12-08):** "All npcs should have animations for their end of the combat system like in the
video", then for which NPCs: "Humanoids + beasts".

**What's wanted:** the beasts' and monsters' side of the Fiery Combat port (task `fiery-combat-port`, spec in
`docs/FieryCombat-Plan.md` on master). Humanoids get Fiery's own clips. Every beast and
non-humanoid monster that fights needs its own matching moments, on its own model:
- a **wind-up** before its attack (a readable tell, held a beat: the grounded feel);
- a **guard or flinch** when it blocks or is hit hard;
- a **stagger or stunned** loop (parried, poise broken);
- **knocked down** (on its side, struggling to rise), while it's Vulnerable to finishers.
Andy's three rules for living things apply (sympathy: a bear rears, a wolf flattens its ears and backs off).

**Where to start:** Kingdoms' Blockbench-model creatures (`client/beasts/BbMobRenderer`, `beasts/Acting`), the
creatures (`client/creatures/CreatureRenderer`), the wild beasts (`client/wild/WildRenderer`, `GrizzlyRenderer`,
`MuskoxRenderer`), and Powers' hit reactions on four-legged models (`client/HitReactionsClient`, `core/MobHurtStances`).
The code side (when each moment plays) comes from `fiery-combat-port`. Agree the hook names there before animating.

## Notes
- 2026-12-08 21:25 2026-12-08 21:40 UTC Claimed by a Claude project thread (Reason Art) at Andy's ask. Asking Andy the scope questions before building; no bot should take this meanwhile. Code side (FieryCombat.STATE, Vulnerable, Poise, Clash on any LivingEntity) merged in #2909; beasts have no pose for those states yet.
- 2026-12-08 21:48 PR #2926 up: code poses on every beast per Andy's 6 answers. Compiles, pr_checks pass, not played.
- 2026-12-08 17:07 PR #2926 is merged into master; moved to Inbox/Done.
