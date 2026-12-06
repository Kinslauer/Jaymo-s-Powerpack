---
type: picklist
source: Stylish combat parity for every power (after docs/StylishCombat-Plan.md)
licence: Ideas only from the reference game: our own names, looks and sounds
status: picked
page: https://claude.ai/artifact/Sf6RuGRPkTEymuJFngsfBJ (db picks/andy)
created: 2026-12-06
tags: [inbox, picklist, powers, combat, parity]
picked: 2026-12-06
---

# Power parity pick-list

Andy (2026-12-06): asked for a pick list giving the rest of the powers parity with Darktide and Arsenal.

Darktide and Arsenal got two passes: the **Darktide overhaul** (#1339) and the **stylish combat** list (24 rows, #2607 to #2694). Some of that already covers everyone: the taunt on `]`, the Flourish meter, jump cancel, enemy steps and dash attacks. The rest is still only for those two: **Flourish payouts** (`Flourish.java` pays Flow to Darktide and faster cooldowns to Arsenal, nobody else), a **step to the foe**, a **stance or mode that keeps the string**, its **own taunt pose**, and **weapon looks** (ink blades, portal light).

These rows give each other combat power the same kind of kit, built on what it already has. Tick what you want, add notes, and answer the questions at the top. Sizes: **S** an evening, **M** one PR, **L** several PRs. Hand of God isn't listed because it has no fighting moves (the sky only).

## Questions

### What order should the powers be built in? ^q-order
**Andy's answer:** Close fighters first: Z Fighter, Web Slinger, Cryo, Gravity, then the rest ^order-melee
One PR per power, like the stylish combat patches.
- (*) **Close fighters first: Z Fighter, Web Slinger, Cryo, Gravity, then the rest** ^order-melee
  They're in melee the most, so they get the most out of the string, steps and payouts.
- ( ) **Shared rows for everyone first, then one power at a time in the order below** ^order-shared
- ( ) **The order the powers appear on this page** ^order-list

### Should fire users (Ember's kit and the Flame Avatar) get rows too? ^q-fire
**Andy's answer:** Yes, in a second list after this one is built ^fire-next
Fire is a kit (`power/ember`, Kindle, Backdraft, Heat), not one of the 12 powers, so I left it off.
- (*) **Yes, in a second list after this one is built** ^fire-next
- ( ) **Yes, add them to this list now** ^fire-now
- ( ) **No, fire stays as it is** ^fire-no

## Shared (every power)

Rules that apply across powers, so each power's rows below stay short.

- [x] **Flourish payouts for every power** `M` ^sh-payouts
  Each power gets its own reward for a high meter, one row per power below. Without this row ticked, those payout rows do nothing.
  For us: `Flourish.tick` gets a per-power hook (`Power.flourish(player, tier)`) in place of the Darktide/Arsenal branch.
  Notes:

- [x] **Changing your power's mode never breaks the string** `S` ^sh-modes-keep-string
  Like the Arsenal's stances: turning into an alien, going up a Z Fighter form, Vapour Form, Snow mode, Weightless or a symbiote form keeps your combo going, and the first blow after it is fast.
  For us: the same rule as the weapon swap in `SwapString`, fired from each power's mode change.
  Notes:

- [x] **Each power gets its own taunt pose** `S` ^sh-taunts
  Like the Arsenal's wide crouch: a pose for each power on `]` (Wind hovers arms folded, Z Fighter cracks his knuckles in his aura, Chrono taps a wrist, Smoke half-fades and beckons, and so on). Quips stay shared.
  For us: new `EmotePose` entries, chosen by power.
  Notes:

- [ ] **Each power marks what you hit with** `M` ^sh-looks
  Like the ink blades and portal light: while fighting, held weapons or fists take the power's look. Rime on Cryo's, gold clockwork shine on Chrono's, dark lensing on Gravity's, a smoke haze on Smoke's, sound rings on Resonance's, a ki glow on the Z Fighter's fists, web strands on Web's, a wind shimmer on Wind's.
  For us: more layer swaps in `ImbuedItemLayerMixin`, plus a fist overlay for empty hands.
  Notes:

- [x] **Two powers, one finisher** `L` ^sh-teamups
  Like Darktide + Arsenal's twin strike: any two players with powers hitting the same foe within a few seconds can finish it together, with a finisher for that pair (a fallback finisher for pairs without one).
  For us: generalise the twin strike from patch 10 (#2682) into a pair table.
  Notes:

## Z Fighter

Has ki, Flash Step (B), five-hit combos, forms, Limit Break and afterimages.

- [x] **Payout: ki flows in** `S` ^zf-payout
  Each tier adds ki a second, and at the top tier Limit Break costs no health.
  Notes:

- [x] **Knock and chase** `M` ^zf-chase
  A combo finisher knocks the foe flying; B while it's in the air flashes to where it's going and hits it again. Up to three chases, each faster.
  For us: `ZFighterCombat` + Flash Step aimed at the flying body.
  Notes: they can also choose to chase in flight and grab like we added. for a different finisher to that combo

- [x] **Flash Step to the foe** `S` ^zf-step
  B at your lock-on target puts you behind it; Back + B puts you in front, out of its swing.
  Notes:

- [x] **Afterimages dodge for you at a high meter** `M` ^zf-afterimage
  At the top two tiers the first hit you'd take strikes an afterimage instead (once every few seconds).
  For us: `ZFighterAfterimage`.
  Notes:

## Web Slinger

Has the swing, Zip, Web Shot, Yank, the V wheel, the glide kick and symbiote forms.

- [x] **Payout: webs come back faster** `S` ^web-payout
  Each tier shortens Zip and Yank cooldowns, and shooters use less fluid.
  Notes:

- [x] **Zip to the foe** `S` ^web-zipkick
  G at a creature (not a block) zips you into it feet first: a kick that staggers it, and you stay in the air for a jump cancel.
  For us: `WebZip` with an entity target.
  Notes: the input should be C, corrupted web comes from all the symbiotes except anti

- [x] **Yank up and keep them up** `M` ^web-juggle
  Sneak + B yanks a foe up into the air rather than toward you; every hit on it while it's up holds it there a moment longer, and a webbed foe is pulled back up to you when it falls.
  For us: `WebLead` + an air-hold on hit.
  Notes: you should have to use b to yank it to you from mid air, you have to manually keep the combo up

- [x] **Symbiote weapon arms swap mid-string** `M` ^web-arms
  Like Darktide's three arms: tap to cycle the tendril weapon arm (blade, hammer, whip, claws) without losing the combo.
  For us: the weapon tendrils (after 0.11.98).
  Notes:

## Cryokinesis

Has Ice Slide, Frost Breath, Ice Shards, Flash Freeze, Ice Wall, Snow mode and Blizzard.

- [x] **Payout: the cold deepens** `S` ^cryo-payout
  Each tier makes freezes last longer and Ice Slide faster.
  Notes:

- [x] **Blade of ice** `M` ^cryo-blade
  Like Darktide's blade of dark water: guarding with empty hands draws a sword of ice that grows with mastery and melts 15 s after its last use. Can't be dropped.
  For us: copy `DarktideBlade`'s pattern.
  Notes: when dropped it melts into an ice dagger after 8-10s, then gone after another 3

- [x] **Slide to the foe** `S` ^cryo-slidekick
  V at your lock-on target lays an ice lane to it and you skate in with a sliding kick that knocks it off its feet.
  For us: `CryoSlide`.
  Notes:

- [x] **Shatter the frozen** `M` ^cryo-shatter
  A combo finisher on a foe in Flash Freeze breaks the ice in a burst of shards that hurts those nearby. Bosses take it as a stagger.
  Notes:

## Gravity

Has Lift, Weightless, Gravity Well, Gravity Wave, the rock ball, sideways falls and the Singularity.

- [x] **Payout: weight on your side** `S` ^grav-payout
  Each tier speeds up Lift and Well cooldowns and makes Weightless last longer.
  Notes:

- [x] **Fall toward the foe** `S` ^grav-fall
  V at your lock-on target turns 'down' toward it for a moment: you fall at it sideways and land a heavy kick.
  For us: the sideways falls from 0.10.11.
  Notes:

- [x] **Hit them while they float** `M` ^grav-juggle
  Blows on a Lifted foe don't knock it out of Lift; B as a finisher slams it down, harder the longer the string.
  Notes:

- [x] **Heavy dash attack** `S` ^grav-dash
  Your dash attack becomes a shoulder slam that brings the foe to its knees.
  Notes:

## Chronokinesis

Has Rewind, Stasis Field, Overclock, Time Bloom, Time Flow and its counters.

- [x] **Payout: the clock runs for you** `S` ^chrono-payout
  Each tier makes Stasis and Rewind cooldowns run faster.
  Notes:

- [x] **Skipped second** `S` ^chrono-skip
  V at your lock-on target: time stutters and you're behind it, with a golden afterimage left where you stood.
  Notes:

- [x] **Banked blows** `M` ^chrono-banked
  Like the late cuts: hits on a foe inside Stasis are held, then all land at once when it ends, with a ticking sound for each one.
  Notes:

- [x] **Overclock dash flurry** `S` ^chrono-flurry
  Your dash attack in Overclock becomes a flurry of hits from several afterimages.
  Notes:

## Wind Control

Has flight, Tailwind, Gale Barrier, Zephyr's Breath, Tempest Kick and Cyclone.

- [x] **Payout: the wind picks up** `S` ^wind-payout
  Each tier speeds up the G, V and B cooldowns and raises your top flying speed.
  Notes:

- [x] **Gust step** `S` ^wind-gust
  A burst of wind carries you to your lock-on target's side, or upward in the air. Three in a row before you need the ground.
  Notes:

- [x] **Keep them up with an updraft** `M` ^wind-updraft
  Your hits on a foe in the air lift it a little, so an air string can run on; Tempest Kick ends it, knocking the foe down to the ground.
  Notes:

## Smoke

Has Vapour Form, Smokescreen, Smoke Double, Smoke Bomb, Smother, Smoke Jet, Banish and Smoke Step.

- [x] **Payout: thicker smoke** `S` ^smoke-payout
  Each tier makes your clouds last longer, and at the top tier Smoke Step is free.
  Notes:

- [x] **Smoke Step to the foe** `S` ^smoke-step
  X at your lock-on target: you puff away and re-form behind it, no cloud needed.
  For us: `SmokeStep`.
  Notes:

- [x] **Vapour lunge** `S` ^smoke-lunge
  Your dash attack goes half to smoke: blows pass through you while you lunge.
  Notes:

- [x] **Doubles copy your string** `M` ^smoke-doubles
  Like the mirror shade: at a high meter your Smoke Double fights beside you, copying each blow a beat late.
  For us: `SmokeDouble`.
  Notes:

## Resonance

Has Pulse, Shatter, Echolocation, Hush, Throw Voice, Tune and Sonic Boom; the heartbeat ring is its starter.

- [x] **Payout: a rising note** `S` ^res-payout
  Each tier makes Pulse and Shatter come back faster, and your hits ring a note that climbs higher as the tier rises.
  Notes:

- [x] **Fight on the beat** `M` ^res-beat
  Blows that land on the heartbeat ring's pulse hit harder and fill the meter more. Off-beat blows are normal.
  For us: the client's heartbeat ring, timed on the server.
  Notes:

- [x] **Echo step** `S` ^res-step
  Sneak + Z throws your voice, then Z again steps you to where the voice landed.
  For us: `ResonanceVoice`.
  Notes:

## Xenoform

The band turns you into one of its aliens, each with its own body and four moves.

- [x] **Payout: the band holds** `S` ^xeno-payout
  Each tier drains the band's charge more slowly.
  Notes:

- [x] **Swap aliens mid-fight** `M` ^xeno-quickdial
  At a high meter, tapping Z switches to the next alien you've dialled with no wait. The string carries over, and the new alien's first move comes out fast.
  Notes:

- [x] **A dash attack for every alien** `L` ^xeno-dashes
  Each alien's body gets its own dash attack (a charge, a pounce, a roll, a slither), not the shared one.
  For us: one per form in `forms/*`.
  Notes:

## Already done

- **Everyone:** the taunt on `]`, the Flourish meter, jump cancel, enemy steps and dash attacks (stylish combat 1 to 3).
- **Darktide and Arsenal:** payouts, steps, stances and arms, late cuts, the mirror shade, looks, twin strike.
