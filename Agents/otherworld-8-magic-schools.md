---
status: running
task: Otherworld 8: the Mage's tree gets conjuration, divination, enchantment and illusion
branch: claude/otherworld-8-magic-schools
with: otherworld-12b-savage
pr: 
mods: kingdoms
versions: 
started: 2026-12-06
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/MageSchools.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/mage-schools.json
  - changes/kingdoms/claude-otherworld-8-magic-schools.md
---
# Otherworld 8: four more schools on the Mage's tree

**Task:** Andy (jl-magic, Q4): the Mage's tree gets the four fifth-edition schools it lacks, each a branch with its own school points, spells learned by level on the tree.

## Plan
- MageSchools class: 11 spells, school points from casting, tree nodes in columns 10-13.

## Notes
- Hooks: Arcana.cast, Mana.cost/intent, Spellcraft cooldown, ClassTrees.blocked/spend.

## Done
(running)
