---
type: picklist
source: choices the agents made in PRs #2810 (reforge) and #2811 (wyvern and pillager follow-up)
status: picked
page: https://claude.ai/artifact/Q2vu2NQdVpJSefuoWUau12 (db picks/andy)
created: 2026-12-06
tags: [inbox, picklist, otherworld-dnd]
---

# Otherworld PRs: choices to check

The agents had to guess at these. Each question starts on what they built, so leave it if you agree.

## Questions

### Reforge: what silver costs without Jaymo's Powers ^q-silver
Silver ingots come from Jaymo's Powers. On a server without Powers there is no silver.
- (*) **A gold ingot instead** ^silver-gold
  What #2810 does now.
- ( ) **No reforge without Powers** ^silver-none
  The smith only salvages.

### Reforge: which affix the lock keeps ^q-lock
An amethyst shard in the off hand keeps one affix and rerolls the rest, for 2 more silver.
- (*) **Always the strongest one** ^lock-best
  What #2810 does now. Simple, no menu.
- ( ) **The one you choose** ^lock-pick
  Needs a small pick screen or cycling with sneak-use.

### Reforge: what it costs ^q-cost
- (*) **1 ingot of the gear's metal and 1 silver; 3 silver and a shard to lock** ^cost-now
  What #2810 does now.
- ( ) **Dearer: 2 metal and 2 silver; 4 silver and a shard to lock** ^cost-more
  Rerolls are rarer.

### Mohknee pillagers: the hide cap ^q-cap
**Andy's answer:** Cap one in three, like the barbarians ^cap-third
The barbarians wear the hide cap one in three. The pillager band always wears a red iron helm, and a cap would replace it.
- ( ) **Keep the red iron helm** ^cap-helm
  What #2811 does now.
- (*) **Cap one in three, like the barbarians** ^cap-third
  Loses the helm on those.

## Rows

- [x] **Merge #2810: the reforge at any realm smith** `M` ^m-2810
  Sneak-use an armourer, weaponsmith or toolsmith holding found gear with affixes. CI green, not played.
  Notes:
- [x] **Merge #2811: wyvern to venom, pillagers in hide coats** `S` ^m-2811
  Wyvern scales and bones are venom; the pillager band wears the riveted hide coat and leggings in the camp's colour. CI green, not played.
  Notes:
