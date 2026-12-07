---
type: picklist
source: SPMovesets' gravity fruit (Atsu-Atsu), its Gravity Maul and its boss, the Void Monk, for a Gravity rework
url: https://www.curseforge.com/minecraft/mc-mods/spmovesets · https://www.spmovesets.com/en/fruit/atsu
licence: SPMovesets: All Rights Reserved · verdict: ideas only (none of its code, art, sounds or names)
status: picked
created: 2026-12-06
tags: [inbox, picklist, gravity]
picked: 2026-12-06
---

# SPMovesets gravity rework pick-list

SPMovesets is All Rights Reserved ("All Rights Reserved unless otherwise explicitly stated", on its CurseForge licence page), and it's Forge 1.20.1, so nothing of it runs here and nothing is copied: these are ideas, built on our own Gravity code. Every move of theirs is below, read from their wiki's own data file: the fruit's six abilities and passive, the Gravity Maul (where Weightlessness and the slam live), the Void Monk boss's gravity attacks, and their seven gravity combos with other fruits. Numbers are theirs, for scale. Each "For us" line says what we already have to build it on. Left out: their energy bar and skill tree, which aren't moves.

## Questions

### What triggers the Weight slam (hit someone in the air and they're slammed down)? ^weight-who
**Andy's answer:** Any melee hit from a Gravity user ^weight-any (note: this should become the air combo slam for gravity)
In SPMovesets only the Gravity Maul does it. Our AirCombo already has a slam, but only as a sneaking blow on a foe you launched.
- (*) **Any melee hit from a Gravity user** ^weight-any
  The power is the hammer: fists, swords, anything. No sneak and no launch needed.
- ( ) **Only blunt weapons in a Gravity user's hands** ^weight-blunt
  Maces, hammers and the rest of the Blunt forms (`form_blunt`).
- ( ) **A Gravity Maul item that anyone can find** ^weight-maul
  Their way: a new weapon; the slam only with Gravity, the hit itself for anyone.

### Where does the area Weightlessness (everyone around a point floats) go? ^float-key
**Andy's answer:** B tapped while you're Weightless ^float-btap
I haven't checked which key combos are free; I'll check the key map before building.
- (*) **B tapped while you're Weightless** ^float-btap
  A B tap now makes everyone around you kneel; while you're weightless it would lift them instead. Ties it to Weightless.
- ( ) **A pick, like Binding Bands** ^float-pick
  A sneak-plus-key variant you choose in place of another.
- ( ) **The Gravity Well's bubble lifts instead of kneels** ^float-well
  Changes what G does.

### Their maul stops all fall damage. Do we? ^fall
**Andy's answer:** Gravity users take no fall damage at all ^fall-none
Your ruling (AI-HANDBOOK): fall damage always applies outside creative, except slow controlled descents and Gravity's Weightless.
- (*) **Keep the ruling** ^fall-keep
  Weightless already saves you from falls; nothing changes.
- ( ) **Gravity users take no fall damage at all** ^fall-none
  A new exception to the ruling.

## The moves you named: Weightlessness, the jump and the slam

- [x] **Weightlessness: everyone around a point floats up, helpless, then falls** `M` ^sp-float
  Theirs: you drive the maul into the ground 2.4 blocks ahead; everyone within 4.5 blocks takes a light hit (3), rises 1.6 blocks and sways there for up to 1.5 s, then falls. Bosses aren't lifted. Floaters count as "in the air" for the slam below.
  For us: our V Weightless only lightens you (and makes others near you heavier). This lifts the crowd: the same `minecraft:gravity` modifiers GravityPower already uses, the held-player stun from Lift so floaters can't steer, a glyph on the ground.
  Notes:
- [x] **Weight: hit anyone who's off the ground and they're slammed straight down** `M` ^sp-weight
  Theirs: a hit on someone 1 block or more up (or floating) pins them an instant, then they drop like a stone; the landing does 6, and 60% of that to anyone within 1.8 blocks.
  For us: widen AirCombo's slam for Gravity users (any airborne foe, see the first question); the landing can use Lift's slam (buried in the ground, debris).
  Notes:
- [x] **Lift-and-slam in one press: everyone near you goes up, then down hard** `M` ^sp-liftslam
  The Void Monk's Weightlessness: lifts everyone near him and slams them into the ground (12).
  For us: Lift's Choke-and-Slam already hauls one held creature up and drives it down, burying it; this does it to everyone around you at once.
  Notes:
- [x] **Boost: take off and fly in short bursts** `M` ^sp-boost
  Theirs (Gravitational Boost): you take off and fly in bursts.
  For us: a B tap inside your Well already launches you 14.5 blocks up, and Fall forward steers a fall; this gives repeatable bursts the way you look while Weightless.
  Notes:
- [x] **Dive: crash down from the air, and the crater drags everyone near into it** `M` ^sp-dive
  The end of their Boost: you dive down and the crater pulls in those nearby.
  For us: Comet Ram already slams what it carries at the end of its run and the Meteor digs real craters (GravityMeteorCrater); this is a straight-down dive with a small crater and a pull.
  Notes: a final b tap sends you crashing
- [x] **Hits on foes in the air do more** `S` ^sp-juggle
  Their Juggler rune: +20% on foes more than 1.5 blocks up, 10% less on the ground.
  For us: a Gravity passive or pick, to go with Weight and the float.
  Notes:

## The rest of their gravity kit

- [x] **Bowling-pin push: a cone that flings foes into each other** `S` ^sp-bowling
  Their Push (base 6): repulsion x1.2, launch x0.8, into a wall x0.6, each pin knocked over x0.45, collisions x0.4.
  For us: GravityPush throws one held creature, and the Gravity Wave's fan throws but bodies don't knock others over. This adds the chain.
  Notes:
- [x] **A well that pulls foes in and sets them orbiting** `M` ^sp-orbit
  Their Pull (Push with Shift): foes are drawn in and circle the point.
  For us: our Gravity Well no longer pulls (now a kneel bubble around you; I didn't find why it was changed). This would be its own move, with foes orbiting instead of piling up.
  Notes:
- [x] **Deadly Mark: your hits stack a seal, and at five it collapses into a black hole** `M` ^sp-mark
  Theirs: 9 on collapse, +20% per charge, two-thirds of that to those near; press again to set it off early.
  For us: we already draw black holes (the Lens, the Singularity); this is a small one per marked foe.
  Notes:
- [x] **Gravity bullets that trap foes in bubbles, then implode** `M` ^sp-bubbles
  Theirs: 5 when the bubble catches someone, 3 on implosion (more for a bigger bubble). The Void Monk's bullets home in a little and pull you down.
  Notes: use the rocks
- [x] **Planets: tear up the ground into two planets that pull together and collide** `L` ^sp-planets
  Theirs: the collision does 12, one planet alone 0.6 of that, anyone crushed between them half; press again to throw the first.
  For us: GravityRocks tears up rock and GravityPlanets throws small planets to travel by; this makes two big ones out of the ground and smashes them together.
  Notes:
- [x] **Gravity Palm: a lunge and a palm strike** `S` ^sp-palm
  The Void Monk's (13).
  Notes:
- [x] **Stone arms that pound the ground in front** `M` ^sp-arms
  The Void Monk's second phase: four stone arms, two blows of 14.
  For us: made from the harnessed rocks (GravityRockOrders).
  Notes:
- [x] **Night falls: a dome of night, meteors where you aim, and at the end the Moon comes down** `L` ^sp-moon
  Their ultimate (170 s cooldown): rain base 2.5, small meteors x1.25, the giant one x3, the Moon x4. The Void Monk's Moon leaves him stunned afterwards.
  For us: we have the Meteor (Event Horizon's C) and Skyfall (Collapsing Horizon's C), and Kingdoms has a real Moon in the sky (SunMoon). A new ultimate or a last stage of the Meteor.
  Notes:
- [x] **1 in 10: a move costs no hunger and comes back at half its cooldown** `S` ^sp-quantum
  Their passive (energy for them; Gravity runs on hunger here).
  Notes:

## Their gravity combos with other powers

### One power each
Their combos fire when two fruits meet on one foe. I found no combo system between our powers, so each is one pair. The partner named is our closest power to their fruit.
- [x] **With Hand of God: lifted, then a pillar of light slams them down** `M` ^sp-c-ascension
  Theirs: Ascension (gravity + the divine fruit), hurting those nearby too.
  Notes: gravity paladins
- [x] **With Darktide: a dark pool where foes sink and can't move, and take 25% more** `M` ^sp-c-pit
  Theirs: Bottomless Pit (gravity + ink), 3 s.
  Notes:
- [x] **With Z Fighter: a crack runs along the ground, lifting blocks and launching everything on its line** `M` ^sp-c-quake
  Theirs: Earthquake (gravity + the shockwave-fists fruit). Resonance (sound) could take it instead.
  Notes: give to earth sorcerers
- [ ] **With Chrono: a cube of still space shuts round them and crushes them** `M` ^sp-c-compress
  Theirs: Compression (gravity + the space fruit), a second in the cube, no moving.
  Notes:
- [x] **A small black hole: everything falls into orbit, then it bursts and flings them out** `M` ^sp-c-collapse
  Theirs: Gravitational Collapse (gravity + the cosmos fruit). We have no cosmos power, so this would be Gravity's own.
  Notes:
- [x] **A ball of field that pulls lightly and shocks and stuns anyone inside** `S` ^sp-c-plasma
  Theirs: Plasma Ball (gravity + lightning), 2 s. We have no lightning power, so it needs a partner.
  Notes: gravity lightning sorcerers
- [x] **A torn-up rock set ablaze falls where they stood and leaves a lava crater** `S` ^sp-c-meteor
  Theirs: Meteor (gravity + fire), lava for 3 s. Our Meteor already does most of this, with no fire power.
  Notes: gravity fire sorcerers

## Already ours
Swap places with a foe (their Shift on the bullets): Trading Places, sneak + Z. Projectiles bending away (the Void Monk's first phase): Event Horizon. A meteor shower: the Meteor.
