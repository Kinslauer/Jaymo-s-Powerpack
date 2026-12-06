---
status: done
task: otherworld-9, fifth-edition feats (oo-feats)
branch: claude/otherworld-9-feats
with: 
pr: 2806
mods: kingdoms
versions: 
started: 2026-12-05
owns:
  - kingdoms Feats.java, FeatsBody.java, FeatsFight.java, FeatsMagic.java (new)
  - small hooks in Saves, Concentration, DamageKinds, Opportunity, Shoves, CatchBreath, Cantrips, MagicMenu, NewSpells, Rituals
  - lang part feats-fifth.json, changes/kingdoms/claude-otherworld-9-feats.md
---
# otherworld-9 feats

**Task:** add the fifth-edition feats we lack (18) to Kingdoms' Feats, each living with the system it changes.

## Plan
- FeatsFight: GWM, Sharpshooter, Polearm Master, Savage Attacker, Tavern Brawler, Defensive Duelist, Dual Wielder, Grappler, Heavy Armor Master
- FeatsBody: Resilient, Durable, Athlete, Keen Mind
- FeatsMagic (new): War Caster, Elemental Adept, Spell Sniper, Magic Initiate, Ritual Caster

## Notes
- Does not touch Stats, Skills, SkillScreen, Presence, Mana (otherworld-7's).

## Done
PR #2806. 18 feats built; build and CI (Build Kingdoms, Powers, Kitchen, change notes) pass; "Pack mods start together" was still pending. Not played.
- 2026-12-06 01:17 PR #2806 is merged into master; moved to Agents/Done.
