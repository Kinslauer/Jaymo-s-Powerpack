# Feathers and the dodge (Powers 0.15.5)

> Since then (2026-11-30) feathers are the pack's one stamina bar: sprinting spends them too (Kitchen's wind is merged in),
> armour no longer shrinks the row, Endurance lengthens it, and what holds it back shows on the bar. One "half-feather" below
> is one point of stamina. The passive blocks no longer take feathers: they are the poise pips beside the bar.

Andy (2026-10-21): Feathers and Elenai Dodge 2 "can replace our dodge system and HUD elements". This page is the
clean-room spec the remake was built from (REA-Prompts' clone checklist: behaviour, not code; evidence for each
requirement; unknowns marked), then what we built and where.

## Why our own
| Mod | Loader / newest | Licence | Can it ship unchanged? |
|---|---|---|---|
| Feathers (ElenaiDev) | Forge, up to 1.20.1 | README says CC BY-NC-SA 3.0, GitHub sidebar GPL-3.0, Modrinth LGPL-3.0 | No: no Fabric, no 26.3 |
| Feathers of Fatigue (Darkona's fork) | NeoForge 26.3, 26.2 ... ; Forge 1.20.1 ... | GPL-3.0 | No: NeoForge only (we're Fabric) |
| Elenai Dodge 2 (ElenaiDev) | Forge, 1.20.x | CC BY-NC-SA 3.0 | No: no Fabric, no 26.3 |

Powers is MIT, so neither GPL nor NC-SA code can come in. Nothing of theirs is copied (code, art, names of classes);
the ideas below are the only thing taken.

Sources: github.com/ElenaiDev/Feathers, github.com/ElenaiDev/ElenaiDodge2.0, github.com/Darkona/feathers-of-fatigue
(README, wiki "How It Plays", release v26.2-1.0.0), CurseForge descriptions as quoted by search results.

## Spec: what the originals do (evidence → our rule)
| Behaviour | Evidence | Ours |
|---|---|---|
| A row of feathers above the food bar, two per icon, 20 = full row | FoF wiki "How It Plays" | Same (`Feathers.MAX` 20) |
| Armour weight holds feathers back, heaviest netherite | Feathers CurseForge, FoF wiki | 0.35 per armour point (`ARMOR_WEIGHT`), drawn grey at the left end |
| Regenerates each second; pause after spending that grows with repeated spends, capped | FoF wiki (rates not given: UNKNOWN) | 1 per 10 ticks after 20 + 10 per spend in a row, at most 60 ticks |
| Strain: red feathers past empty (default 6), repaid first and slowly | FoF wiki | Same, repaid at half speed, double at rest (still or crouching) |
| Exhaustion: no strain left → can't exert until 30% back | FoF wiki | Same (`RECOVER_SHARE` 0.3): any feather or strain left lets one more move through, and running past the strain exhausts you; the row goes pale and shakes |
| Rest speeds strain repayment; sleep restores everything | FoF wiki | Same (a sleep long enough to count) |
| Cold stops (Feathers) / slows (FoF) regen | Feathers CurseForge, FoF wiki | Halves it: snowy ground or freezing (`COLD_REGEN`) |
| Heat: Nether / fire hold feathers back (4 in FoF's example), Fire Resistance stops it | FoF wiki | 4 held back in the Nether, none with Fire Resistance |
| Hunger ≤ 6 slows regen (FoF, off by default) | FoF wiki | On: halves it (`HUNGRY_FOOD` 6) |
| Endurance potion: golden bonus feathers on top | Feathers, FoF wiki | Golden feathers come from powers instead (`Feathers.addBonus`) |
| Other mods spend feathers through an API | Feathers README, FoF wiki | `Feathers.canSpend / spend / refund` |
| Dodge key, default Alt; alternative: double-tap a movement key | Elenai Dodge 2 CurseForge | Left Alt (`key.jaymospowers.dodge`) and our double-tap Sneak (kept from Combat Roll days) |
| Dodging costs feathers; armour weight matters | Elenai Dodge 2 CurseForge | 6 (three icons) a dodge (`Dodge.COST`); armour shortens the row |
| Dodge distance, cooldown, i-frames | not found: UNKNOWN | 0.85 b/t hop + 0.2 up, 10-tick cooldown, 5-tick window where melee and projectiles miss |
| Mounts with their own feathers, potions, Curios ring | FoF wiki | Not built |
| Sprint and jump costs | FoF wiki | Only in armour, by its weight (see "Fighting in armour" below); unarmoured sprinting and freerunning stay free |

## What we built
- `stamina/Feathers` (server; synced to the owner as one packed long, `jaymospowers:feathers`): the row, weight, heat,
  strain, exhaustion, regen and its slowdowns, sleep, golden bonuses. Spending order golden → row → strain; regrowth
  strain → row → golden.
- `stamina/Dodge`: the `dodge` packet (client → server), the rules (`canDodge`: on the ground, `Ledge.canHang`, not
  on a ledge, not using an item), the cooldown, the evasion window (`ALLOW_DAMAGE`; never for damage that bypasses
  invulnerability or explosions), hunger 0.4, sound and puff, and `Dodge.onDodge` for powers.
- `client/stamina/DodgeClient`: the key and the double-tap Sneak (with Combat Roll's old guards: not while clinging or
  hanging from a bar, nor 10 ticks after; not on Web's double-Sneak yank), direction from the movement keys turned by
  your facing, back with none held. The hop is applied on the client at once.
  Now: one move per press (the key going down, not its repeats); back only while locked on (unlocked, Back is dropped,
  nothing held rolls forward, Back alone does nothing); the key held 4 ticks into a ground roll makes the long roll
  (`Dodge.HOLD_TICKS`, `LONG_ROLL_TICKS`, synced as `Rolling.extended`), and held to its end it goes on into prone.
  Andy (2026-11-23), to make heavy (red-glint) blows easier to slip and answer on your feet: a tap on the ground is
  now an upright dash (`Dodge.DASH_SPEED` 0.7 along, `DASH_UP` 0.08 up, no tumble, same cost and evasion window,
  `Rolling.dash`); held `HOLD_TICKS` the dash goes on into the long roll; let go before the roll ends to come up on
  your feet, still held at its end and you go prone. The landing roll is still a roll.
  The dash's pose is `DodgeRollPose`'s (`Roll.dash`, `stance`): planted feet with the hips dropped to match, the upper
  body leaned into the way about the hips (`PoseBlend.bend`), a guard, the head level.
  Andy (2026-11-25), "tap for a dodge and hold for a roll" (Arc Raiders) and a longer hold for prone. One press, timed
  from the press (`Dodge.ROLL_HOLD_TICKS` 5): let go before 5 ticks (0.25 s) = the dash; held at 5 = the long roll
  (9 ticks); held as the roll ends = prone. Andy (2026-11-28, MGSV's prone as the reference, his pick "A"): there's no
  crouch stop any more (it was a crouch until 26 ticks, then prone): the roll goes straight on into a slide onto the
  belly, pushed along the roll's way (`Dodge.PRONE_SLIDE_SPEED`), drawn by `ProneTransition`'s slide (the body pitches
  over in one go, the arms come forward to catch it, the legs settle last; the first-person view follows). Let go at
  any point in the roll and it finishes and you stand. A landing roll goes long held `LANDING_HOLD_TICKS` (3) into it,
  then the same slide into prone, timed from the press in the air. Animation hand-offs: the roll out of a dash starts from the
  dash's stance (`Roll.carry`, `DASH_HANDOFF`, synced as `Rolling.fromDash`) and turns evenly (`Dodge.rollShare`);
  BodyWeight fades out and in round every dodge (`DodgeRollPose.weightKept`); ProneTransition goes down from as far
  into a crouch as the body was drawn (`CrouchPose.bendShown`), and out of a roll by its slide (`SLIDE_TICKS`).
- `client/stamina/FeathersHud`: the bar and the poise pips, over the hotbar (it was a row above hunger). Old art
  `textures/gui/feathers.png` from `tools/gen_feathers.py` (9x9 icons on vanilla's HUD grid).
- Powers (Andy: the powers that had extra dodges get extra feathers): Darktide +12 golden (`DarktideDodges`; dashes cost a dodge's feathers, a landed flurry refunds them; the
  evasion Flow now fires on our dodge), Web +20 golden (`WebRolls`; each counter spends a dodge's worth), Corrupted
  mode +12 golden and every dodge is the blink (`ZFighterCorruption`), Chrono +12 golden (`ChronoFlow.DODGE_BONUS`; its own Time Flow roll charges stay as they were).
- A perfect dodge (started in the last `Dodge.PERFECT_TICKS` before the blow lands) gives back the stamina that dodge took
  (`Dodge.payBack`), on top of its counter; `FeathersHud` shows what came back in gold, and what any spend took as a
  pale trail. Kitchen's own dodge has no perfect dodge, so nothing changes there.
- Combat Roll left the pack (its HUD and its enchantments with it).
- (0.15.74) The roll animation is ours now: `client/stamina/DodgeRollPose`, synced by `Dodge.ROLLING`.

- The flip: Dodge pressed in the air off a jump, with a weapon in hand (`combat/Armed.kind`) and Weapon Forms learnt
  (`KingdomsCompat.knowsForms`), turns a somersault the way you hold (`Dodge.canFlip`, `Dodge.Flip`, `FLIP_*`): once a
  jump, `FLIP_COST` feathers, a small push, the same evasion window, and a lift only for `Dodge.flipLift` (a `LIFT_POWERS` holder, anyone who may fly, Strength, brawn). `Dodge.Rolling.flip` tells everyone's
  `DodgeRollPose` to turn it in the air (no drop, the weapon arm left out), and your first-person view turns with it.

## Fighting in armour (Andy's picks from Knights & Heraldry, ideas only: it is all rights reserved)
Three things, all in Powers, none with a bar or a screen of its own.
- **Fighting stamina** (`stamina/Exertion`, on `Feathers.drain`): armour has a load, 0 (nothing on) to 1 (plate head to
  foot; mail weighs 0.6 of plate, padding 0.2, by piece: chest 0.4, legs 0.3, helmet and boots 0.15 each,
  `core/ArmourKind.load`). In full plate sprinting wears 2.6 half-feathers a second off the row (regrowth is 2), a jump
  1, a swing 1.5, a blow taken 2; everything is times the load, so the unarmoured tire of none of it. It wears off
  golden feathers, the row, then the red strain, set against the regrowth and without the pause a dodge brings. Run dry (the pale, shaking row; by
  this or by over-dodging) and the next blow that lands knocks the weapon out of your hand, a few blocks away, whole
  (`DroppedArms.knock`), once each time you run dry. Adrenaline halves the wear and keeps the hand closed; the downed
  tire of nothing.
- **Weapon sweet spot** (`combat/Blows.measure`, `combat/WeaponKind`): each kind of weapon has a band of its own reach
  it hits hardest in (dagger, claw, fist weapon 0-60%; axe, mace 30-80%; sword 35-85%; rapier 40-90%; greatsword
  45-90%; hammer 40-88%; staff 50-92%; polearm 55-95%; spear 60-97%). The middle 30% of the band does 1.1x; outside it
  the blow falls to 0.7x by 30% of the reach further out or in. Distance is eye to the nearest of the body struck; the
  reach is Better Combat's for the weapon (two-handed bonus included), else vanilla's. Players' attacks and spear
  stabs, and Kingdoms' fighters when they swing a weapon's own moves (`jaymospowers.weapon_swing`); Weapon Forms' and
  powers' scripted blows are left alone. A ring in your ear at the heart, a dull thud off it.
- **Cut, thrust, blunt** (`Blows.meetArmour`, `core/ArmourKind`): a blow's damage before armour is times

  | | padding | mail | plate |
  |---|---|---|---|
  | cut (swords, greatswords, claws) | 1.15 | 0.6 | 0.7 |
  | thrust (daggers, rapiers, spears) | 1.0 | 1.25 | 1.1 |
  | blunt (maces, hammers, staves, fist weapons) | 0.75 | 1.1 | 1.35 |

  An axe is a cut and a blunt blow evened out (0.95 / 0.85 / 1.025), a polearm a cut and a thrust (1.075 / 0.925 /
  0.9). The piece asked is the one over the lock-on's region (head: helmet; torso, arms: chest piece; legs: leggings),
  else the chest piece; a bare place or a broken piece is 1. Armour wears by what it is asked to stop, so a mace wears
  plate faster still. A piece's kind: the tags `jaymospowers:cloth_armor`, `mail_armor`, `plate_armor` (Kingdoms adds
  its sets and Epic Knights' to them), else its name, else its equip sound, else plate. Weapons and armour say theirs
  in one grey tooltip line.

## To check in game
1. The row sits right above hunger; air bubbles and a horse's hearts push it up, not over it.
2. Full netherite leaves 13 of 20 (seven grey half-feathers at the left).
3. Alt and double Sneak dodge left/right/back/forward by your keys; no dodge in the air, on a ledge, clinging, eating.
4. A zombie's swing or a skeleton's arrow landing right as you dodge misses (a sweep puff).
5. Unarmoured: three dodges leave one icon; the fourth runs into red strain; the fifth spends the last of the strain
   and the row goes pale and shakes, with no dodging, until it's a third back.
6. Darktide's Riptide Dash, Web's counters and the Corrupted blink still work and draw golden feathers first.
7. Freerunning: dropping off a cling with Sneak never dodges.
8. Unarmoured: sprinting, jumping and fighting never touch the row. In full iron: a straight sprint empties it in about
   25 seconds and leaves it pale about 4 seconds later; standing still it comes back.
9. Pale row, then take a zombie's hit: the sword flies out of your hand, lands a few blocks behind you and can be
   picked up after a moment. A second hit while still pale knocks nothing more.
10. A sword on a leather, a chainmail and an iron armour stand's worth of zombie: the chainmail one clinks and takes
    least; a mace on the iron one crunches and takes most. Tooltips name each piece and each weapon.
11. A spear at full reach rings; the same spear point-blank thuds and does about 0.7 of it. A dagger is the other way round.

## Backflip and combos (2026-11-29)
Andy: "backflip should be acquired with agility stat, and activated with a backward dodge and jumping shortly after
initiating the dodge"; dashes were "still disjointed mid combo". A backward dash then Jump within
`Acrobatics.BACKFLIP_WINDOW` (6 ticks) throws the backflip (`Dodge.chainOnBackDash`); 20 Agility (`BACKFLIP_AGILITY`), the
Backflip perk or a power gives it. The dash no longer takes over the body (`DodgeRollPose.takesOver`): weapon stance,
parry, swings and Fresh Animations carry on under its legs and lean.

## The dodge from the ground up (2026-11-30)
Andy, with a clip of another game's dodging: "this is perfect. an exact copy of this system for every dodge direction, except ours
has backflips, and you should only be able to dodge roll once, but as many dashes as you have stamina. please remove all of our
current dash/dodging. and start ground up". What's above about how the dash and the rolls move and look is history; the evasion's
rules, the flip in the air and the stamina still hold. The rules are the clip's; the motions are our own.

His answers: a back dash then Jump stays the backflip; only the ground's dodging goes (the air's moves, boxing's evades, the
powers' dodges, the evasive and the landing roll stay); one roll until you're back upright; holding on slides you into prone.

| | Dash (tap) | Roll (held 5 ticks) |
|---|---|---|
| Way | any of the eight, locked on or not; nothing held: forward, or back while locked on | the dash's |
| Ground covered | about 2.6 blocks in 6 ticks | about 4.1 blocks in 12 |
| Drawn | 14 ticks | 12 over, 7 rising |
| Stamina | 4 | 6 in all |
| Blows miss | 5 ticks | 8 ticks |
| Again | every 12 ticks (a press in the last 4 is kept) | once upright again; dashing out of one is free to |

- **One system**: in Combo Clash's combat mode too. On the ground its dash no longer answers (`ClientCombatMixin`); in the air it's
  still the air combo's cancel, but for a hard fall about to land with no air combo on (the landing roll, `DodgeClient.landingSoon`), and stunned it's still its evasive. A dodge ends a swing under way, the string keeping its
  place, with no wait before the next blow (`ComboClashCompat.dodged`); a blow after a forward one is a lunge.
- **The look** (`client/stamina/EvadePose`, keyed in `EvadeKeys`): the body turns to face its way (a back dash doesn't). Every
  frame its boxes are measured and the lowest stood on the ground, so it can't sink in. `tools/evade_preview.py` reads the same
  rows, draws each motion and measures the ground and the limbs against the trunk: run it after changing a row.
- A dodge starts from however the last had the body. Cancels are hard cuts both ways (Andy, 2026-12-03: "the cancel should
  actually cancel the previous animation and clearly play the dash, and the dash itself can be canceled into the punch
  animation, dont try to blend it"): a dodge out of a swing cuts the swing on the spot (`ComboClashClient.cutForDodge`, before
  the server's cut arrives), Combo Clash's motion isn't drawn while the dodge has the body (`PlayerPoserMixin`), Z Fighter
  blows drop out at once (`ZFighterComboPose`), and the dash's limbs and turn are all there from frame one; a blow thrown
  out of a dodge takes the body the same frame, and Combo Clash starts its clip with no fade in (`CombatAnimMixin`,
  `EvadePose.cutIn`). A held heavy is still carried through a dodge, drawn under nothing, and back after.
- The third-party dodge clips (`longroll`, `evade_one` to `three`) no longer play: they were drawn over ours. (Since
  2026-12-13 the evades play again for the acrobatic, below.)

## The looks picked back (2026-12-13)
Andy: "i remember several iterations of dashes and rolls ... i think the front roll and dash animations were better". From
a page of every version we'd had he picked, for both packs, the look only:
today's distances and timing stay.

- **Roll**: the rebuild's keyed roll above. Fiery Combat's roll clip (PR #2909) no longer plays over it, in either pack.
- **Back and side dashes**: the upright lunge of Nov 23 to 30 (DodgeRollPose's dash, `EvadePose.lunge`): planted on the
  feet the way it goes, hips dropped by the legs' spread, the upper body leaning in, the guard up, the head level, no turn.
  A dash more than 60 degrees off ahead is one (`EvadePose.UPRIGHT`). A dash ahead is still the low skid.
- **Forward dash in Combo Clash's combat mode** (Powers): its own forward dash motion, played by the server for everyone
  (`ComboClashCompat.clashDash`), not ours. Out of combat mode, and in Vanilla+, it's the low skid.
- **Acrobatic dashes**: Andy, "web, wind and high agility should get the legends dodges that are more acrobatic". Web and
  Wind holders, and anyone with the backflip's 20 Agility (`Dodge.acrobatic`; in Vanilla+, its practice Agility), dash as
  the Legends Core's evades: `evade_one` ahead, `evade_two` behind, `evade_three` to the side (mirrored to the left), played
  over the 14 ticks the dash is drawn (`CoreMotionPal`). Not in your own first person, where ours is drawn. Their roll is
  the keyed one with everyone's. This beats Combo Clash's dash.
- How a dash is drawn is decided once as it starts (`Dodge.look`) and synced with it (`Dodge.Rolling.look`); your own
  client works it out at once and takes the server's word when its copy comes back (`DodgeClient.look`).
- Vanilla+ drew its dodge twice a frame (`FreerunAvatarRendererMixin` and `DodgeAvatarRendererMixin` both): the body turned
  and rolled twice and sank. Only `DodgeAvatarRendererMixin` draws it now, as in Powers.
