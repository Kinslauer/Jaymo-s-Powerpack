---
type: picklist
source: Andy, after a Minecraft combat video: "every weapon needs a reason to use it and we should add a scythe"
url: https://claude.ai/artifact/Fw1qZideQ2WSQm6w3EcCxY · docs/Scythe-Plan.md · https://www.youtube.com/watch?v=WaAaS6nL8iY
licence: a video of suggestions · verdict: ideas only
status: waiting-for-picks
created: 2026-12-06
tags: [inbox, picklist, scythe, combat]
---

# Scythe pick-list

The pack already has a war scythe in six tiers, plus the tinkered farm scythe, the Bane's Hornscythe and the Reaper's Soul Scythe. What it lacks is a reason to carry one: the claymore hits harder at the same speed and sweeps wider, the glaive has the same 360° whirl and learns Weapon Forms moves, and every big weapon already hits everyone in its arc. The plan (docs/Scythe-Plan.md) gives the scythe one job nobody else has: the more foes it catches, the harder it cuts. My suggestions are picked on the questions; tick the steps you want built.

## Questions

### A new scythe, or give the one we have a reason? ^new-or-rework
Four scythes exist already (war scythe in 6 tiers, farm scythe, Hornscythe, Soul Scythe).
- (*) **Rework the scythes we have** ^rework
  No new item; all four get the new behaviour.
- ( ) **A new scythe item beside them** ^new-item
  A fifth scythe; the old ones stay as they are.

### What makes it the crowd weapon? ^reason
Every two-hander already sweeps wide, so a wider arc alone won't set it apart.
- (*) **Mowing plus the draw cut** ^mowing
  Damage grows with each foe caught (+20% each past the first, up to +60%); flat cuts push foes sideways, the whirl throws them out.
- ( ) **A wider arc only (the video's idea)** ^arc-only
- ( ) **Knockback only** ^knock-only

### Is it clumsy against a single foe (0.85x damage)? ^lone
- (*) **Yes, that's its weakness** ^lone-yes
  Sword or claymore for duels, scythe for crowds.
- ( ) **No, only the crowd bonus** ^lone-no

### The arc-widening enchantment ^ench
"Reach" already means how far a weapon reaches in this pack.
- (*) **Swathe I-III: 207°, 227°, 247°** ^swathe
  Close to the video's 240° top; today's arc is 187.5°.
- ( ) **Call it Reach, as in the video** ^reach-name
- ( ) **No enchantment** ^no-ench

### Weapon Forms moves for the scythe ^forms
It's in no forms family today, so it has no learned moves.
- (*) **Join the spear family now, as the glaive did** ^forms-spear
- ( ) **A scythe family of its own (bigger job)** ^forms-own
- ( ) **No forms** ^forms-none

### Which scythes mow? ^which
- (*) **All of them: war scythes, farm scythe, Hornscythe, Soul Scythe** ^which-all
- ( ) **Only the six war scythes** ^which-war

### Should poor realms' levy carry war scythes, and mow? ^levy
- (*) **Yes, about 1 guard in 4 instead of a spear** ^levy-yes
- ( ) **No** ^levy-no

### The rest of the video (dagger with Pressure, thorn hook, fletching arrows, mob magic) ^rest
- (*) **A pick list of them after this, plus a check of every weapon's niche** ^rest-later
- ( ) **Leave them** ^rest-leave

### Approve the lore paragraph "The levy's scythe"? ^lore
A levy's war scythe is the village's farm scythe with its blade reset straight; it was made to walk into a crowded field, which is why the levy lines its farmers up against a charge.
- (*) **Approve** ^lore-yes
- ( ) **Change it (say how in the note)** ^lore-change

## Steps

### By what players notice most
- [ ] **Mowing: the more foes one swing catches, the harder it cuts** `M` ^sc-mowing
  +20% to each foe for every foe past the first, up to +60% at 4; one foe alone takes 0.85x. A tooltip line says so.
  For us: a new combat/Mowing class and a mixin on Better Combat's server attack handler, which already lists every foe a swing caught.
  Notes:
- [ ] **The draw cut: foes slide sideways, the whirl clears space** `S` ^sc-drawcut
  The two flat cuts push each foe half a block the way the blade travels, bunching them for the next swing; the 360° whirl throws everyone out.
  For us: in Mowing, using the swing direction the server already records (SwingCuts).
  Notes:
- [ ] **Swathe enchantment I-III widens the cut** `S` ^sc-swathe
  +20° a level on the flat cuts (to 247° at III). Rare, scythes only.
  For us: an enchantment file and one line in TwoHandedSweepMixin.
  Notes:
- [ ] **Scythes learn the spear family's forms** `S` ^sc-forms
  Mill Charge and the spear arts work with a scythe, as they do with a glaive.
  For us: add the scythes to Kingdoms' form_staves tag.
  Notes:
- [ ] **The levy carries war scythes, and NPCs mow too** `M` ^sc-levy
  Poor realms' guards sometimes hold a war scythe; a surrounded guard mows like a player.
  For us: GuardKit.weapon, and Mowing in Kingdoms' fighting AI.
  Notes:
- [ ] **A scythe family of forms of its own (later)** `L` ^sc-ownforms
  Reaping moves of its own, such as a low cut that trips everyone in the arc.
  For us: its own plan, a ScytheForms beside SpearForms.
  Notes:
