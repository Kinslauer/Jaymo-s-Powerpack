---
status: done
task: otherworld-10 fifth-edition traits on our heritages (oo-races)
branch: claude/otherworld-10-heritage-traits
with: 
pr: 2807
mods: kingdoms
versions: 
started: 2026-12-05
owns:
  - kingdoms/.../BloodTraits.java
  - kingdoms/.../Heritage.java (card line, dealt hook)
  - kingdoms/.../ClassPerks.java (heavy armour line)
  - Charm, Fear, Forgetting, Geas, MindSpells, Scrying, ScryingOrb, Song, SentientBlades (save call sites)
  - lang part blood-traits.json
---
# otherworld-10: fifth-edition traits on our heritages

**Task:** map fifth-edition race traits onto our heritages (no new heritages), only what each lacks.

## Plan
- BloodTraits class (table of traits per heritage), hooks in Heritage.dealt, ClassPerks, the save call sites.

## Notes
- Skipped: Emberborn fire resistance (already immune), Dragonblood (breath and resistance exist), Heartlander "a little of everything" (free points exist).

## Done
(in progress)
- 2026-12-06 01:17 PR #2807 is merged into master; moved to Agents/Done.
