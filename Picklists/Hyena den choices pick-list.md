---
type: picklist
source: choices the agent made in PR #2831 (otherworld-12d, the hyena den)
status: picked
page: https://claude.ai/artifact/VpQSsjevUq1g5G7k59maeR (db picks/andy)
created: 2026-12-06
tags: [inbox, picklist, otherworld-dnd]
---

# Hyena den: choices to check

PR #2831. An old burrow in the mound veld (about 1 in 10 chunks there): a low dome of coarse dirt with a small chamber, a doorway and a bone block at its heart, with two hyenas and a pup. Hyenas drift home to it, and hyenas without a den breed four times slower. Leave a den alone and a gift drops at its mouth when a pup is born nearby, and one meal from your hand makes its hyenas your friends instead of two. Dig into it or hurt a pup and you lose those favours; hyenas still only fight if struck. CI green, not played. Each question starts on what the agent built.

## Questions

### Losing the den's favour ^q-forgive
**Andy's answer:** Forgiven by bringing the clan meat ^forgive-meat
(note: or a fresh corpse, dragging anything larger than you should slow you depending on strength stat)
- (*) **For good** ^forgive-never
  What #2831 does now.
- ( ) **Forgiven after a while (a few days)** ^forgive-time
- ( ) **Forgiven by bringing the clan meat** ^forgive-meat

### What counts as disturbing a den ^q-dig
- (*) **Breaking dirt, coarse dirt or bone within 5 blocks of its heart, or hurting a pup** ^dig-wide
  A trench dug near a den counts.
- ( ) **Only breaking the den's own blocks, or hurting a pup** ^dig-den
  Needs a den block of its own instead of any bone block.

### Telling the player ^q-msg
There are no messages, so nobody knows the favour exists or that they lost it.
- (*) **Add short hints** ^msg-yes
  e.g. "The clan watches you pass their den." / "The clan won't forget this."
- ( ) **Leave it silent** ^msg-no

## Rows

- [x] **Merge #2831: the hyena den** `S` ^m-2831
  Notes:
