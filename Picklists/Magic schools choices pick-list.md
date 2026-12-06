---
type: picklist
source: choices the agent made in PR #2818 (otherworld-8, the four new magic schools on the Mage tree)
status: picked
page: https://claude.ai/artifact/AmdU7CZ18RwLEkhTELYESL (db picks/andy)
created: 2026-12-06
tags: [inbox, picklist, otherworld-dnd]
---

# Magic schools: choices to check

PR #2818 adds four columns to the Mage's tree, learned by class level (4, 9 and 14), not by scroll. Conjuration: Spectral Steed, Dimension Door (up to 32 blocks where you look), Spectral Hounds. Divination: Seer's Sight (outlines creatures), Ore Sense, Read the Weakness. Enchantment: Calm Emotions, Hypnotic Pattern. Illusion: Invisibility, Mirror Image (a decoy of you), Looming Image (a frightening sigil). Each school earns its own points: every 4 casts of its spells give 1, and a school's 2nd and 3rd spells cost them. CI green, not played; no icons yet. Each question starts on what the agent built.

## Questions

### The Mage's existing schools ^q-old
**Andy's answer:** Also make warding and mending tree schools ^old-more
The plan said the Mage had fire, arcane, warding and mending. The tree really has arcane, fire, frost and storm; warding and mending are only scroll spells. The agent gave school points to arcane, fire, frost and storm.
- (*) **Fine as built** ^old-tree
- ( ) **Also make warding and mending tree schools** ^old-more
  Two more columns on the Mage tree, from the scroll spells we have.

### Enchantment has only two spells ^q-ench
**Andy's answer:** Put charm and hold on the tree too ^ench-tree
Charm, command, suggestion and hold already exist as scroll spells, so the agent didn't repeat them.
- (*) **Two is fine** ^ench-two
- ( ) **Put charm and hold on the tree too** ^ench-tree
  Same spells, also learnable from the tree.

### Invisibility overlaps the Thief's vanish ^q-invis
**Andy's answer:** Keep both ^invis-keep
- (*) **Keep both** ^invis-keep
- ( ) **Swap the Mage's for something else** ^invis-swap
  e.g. Blur: blows against you miss more often for a while.

### Spectral steed and hounds ^q-summons
**Andy's answer:** Make them drop nothing ^summons-nodrop
They are real horses and wolves removed on a timer, so killing one can drop vanilla loot (never the saddle).
- (*) **Make them drop nothing** ^summons-nodrop
  A small fix before merging.
- ( ) **Leave as built** ^summons-keep

## Rows

- [x] **Merge #2818: four new schools on the Mage tree** `L` ^m-2818
  Notes:
- [x] **Icons for the twelve new spells** `S` ^icons
  Our own scripted icons instead of the default tile.
  Notes:
- [x] **Show each school's points on the class tree screen** `S` ^points-ui
  Today you only see them in chat and tooltips.
  Notes:
