---
type: picklist
source: Andy 2026-12-06: "add a new flintlock blunderbuss and musket model if possible using tacz framework, then extending that to all our old world firearms"; guide https://tacwiki.mcma.club/model_guide/
status: picked
page: https://claude.ai/artifact/3HeLQCMamFPyjwDTZq9hee (db picks/andy)
created: 2026-12-06
tags: [inbox, picklist, guns]
---

# Flintlocks on TaCZ: before we build

We did this once: on 2026-10-14 the flintlocks became TaCZ guns (our own models), and on 2026-10-22 they were taken out because you didn't like them (commit "Take out the TaCZ flintlocks"). Today the guns are WeaponMod's items drawn with our own GeckoLib models and animations (art/guns: musket, blunderbuss, flintlock, musketoon, handgonne, arquebus). The TaCZ Overhaul 2.1 jar is code only (optics, handling, stamina, mags, ballistics, physical drops, all Forge 1.20.1): it has no gun models, so the new models are ours, built to the wiki guide's rules. Each question starts on my suggestion.

## Questions

### What didn't you like about the October TaCZ flintlocks? ^q-why
**Andy's answer:** The models looked wrong ^why-models
(note: there wasnt any hammer falling, spark or reload animation, and the weapons were held incorrectly in hand)
Write it in the note box; it decides what changes this time.
- (*) **The models looked wrong** ^why-models
- ( ) **The animations or how they sat in the hand** ^why-anim
- ( ) **How they handled (TaCZ's firing, reload, ammo)** ^why-handling
- ( ) **Something else (say in the note)** ^why-other

### Who uses the TaCZ versions? ^q-who
- (*) **Everyone: players and NPCs (musketeers, pirates, caravan guards, early gunners)** ^who-all
  One gun everywhere. The NPC code switches from WeaponMod's items to the TaCZ guns.
- ( ) **Players only; NPCs keep what they have** ^who-players

### What happens to WeaponMod's guns? ^q-old
- (*) **Replaced: hidden and swapped for the TaCZ ones** ^old-replace
- ( ) **Kept beside them** ^old-keep

### TaCZ Overhaul's handling on our flintlocks ^q-overhaul
Overhaul's code works on TaCZ guns, so once it's ported it would apply to these too. The port still needs M1k3hh's permission in writing on file.
- (*) **Yes, once ported; build the flintlocks first** ^ov-later
- ( ) **No, flintlocks stay plain TaCZ** ^ov-no

## Rows: which guns, in order

- [x] **Flintlock musket** `M` ^g-musket
  New model to the guide (48 grid to a metre, gunmetal and wood colours), TaCZ positioning groups, its own reload (powder, ball, ramrod).
  Notes:
- [x] **Flintlock blunderbuss** `M` ^g-blunderbuss
  Notes:
- [x] **Flintlock pistol (and the pair in each hand)** `M` ^g-pistol
  Notes:
- [x] **Musket with bayonet** `S` ^g-bayonet
  Notes:
- [x] **Musketoon (fires cannonballs)** `M` ^g-musketoon
  Notes:
- [x] **Handgonne** `M` ^g-handgonne
  Notes:
- [x] **Arquebus** `M` ^g-arquebus
  Notes:
- [x] **The Void Armory's flintlocks** `S` ^g-void
  Notes:
