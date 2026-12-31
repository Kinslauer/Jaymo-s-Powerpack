---
type: picklist
source: Dante and Vergil's moves in Devil May Cry 3 to 5, for Pocket Arsenal and Darktide
url: none (from what's known of the games)
licence: Capcom, all rights reserved · verdict: ideas only, our own names, looks and sounds (as you ruled for stylish combat, 2026-12-02)
status: waiting-for-picks
created: 2026-12-31
tags: [inbox, picklist, arsenal, darktide, combat, stylish-combat]
---

# Dante & Vergil's moves for Arsenal and Darktide pick-list

Moves the two powers don't have yet, plus five of yours that stopped working when the fight was rebuilt. Checked against the code on master (Powers 0.41.65), not played. Ideas only: none of the games' names, rank words, sounds or art. Three rows are ticked because you already said yes to them on 2026-12-31. Picking page with pictures: https://claude.ai/artifact/FNG6zbQ5FxEMwWzth6k7LP

Sizes: S is small, M is a normal pull request, L is several.

## Questions

### Where do the new moves go? ^dmc-q-input
F is each stance's button already, and most of the letters are taken.
- (*) **Hardly any new keys** ^dmc-q-nokeys
  Moves grow out of what you already do: shoot in the middle of a dodge, let a held swing go, press F in the air. Every row below is written this way.
- ( ) **F plus a direction** ^dmc-q-dir-f
  Forward + F and back + F do different things. Closer to Dante, but in Far you often walk forward while F charges a shot, so the two would fight.
- ( ) **One new key for all of them** ^dmc-q-newkey
  F stays as it is. The new moves share one key you can rebind.

### In Close, what should F + a click do? ^dmc-q-close-f
In December you put the throw on F + left click and the blade spin on F + right click. The new fight now uses those for the tackle and the kick.
- (*) **Throw and spin, in Close only** ^dmc-q-close-swap
  Your December keys come back. The tackle and the kick stay in the other three stances, and a raised shield still bashes.
- ( ) **Leave the tackle and kick alone** ^dmc-q-close-key
  The throw and the spin share a new key: tap to throw, hold to spin.

### Should the style meter come back? ^dmc-q-meter
Flourish went out with the old fight on 25 December and nothing fills it now. The mirror shade can't appear without it, and your rule that ultimates wait for 90% isn't being kept.
- (*) **Yes, for everyone, as it was** ^dmc-q-meter-all
  Mixing up your blows fills it, repeating yourself drains it, getting hit drops it. The 90% rule works again.
- ( ) **Only for Arsenal and Darktide** ^dmc-q-meter-two
  Nobody else sees a meter.
- ( ) **No, leave it out** ^dmc-q-meter-no
  The mirror shade then rises at full Flow, and ultimates only wait for their cooldown.

### Should Arsenal have a form to burst into? ^dmc-q-dt
Like Dante's demon form.
- (*) **Yes, for a short time** ^dmc-q-overdrive
  It spends the meter. If the meter stays out, it spends the blows your rift arms have stored.
- ( ) **No form, but a high meter makes the stances stronger** ^dmc-q-passive
  Nothing to switch on.
- ( ) **Neither** ^dmc-q-no-dt
  The rows under The rift takes over drop out, except the one about the blades.

### Who gets the flintlock moves? ^dmc-q-flintlock
Every Arsenal can pull the pair in Far today.
- (*) **Every Arsenal, in Far** ^dmc-q-any-far
  The Void Arsenal keeps its extra damage and darker look.
- ( ) **Only the Void Arsenal** ^dmc-q-void-only
  They become part of what corruption gives you.

### How should Darktide's stillness show? ^dmc-q-stillness
Only matters if you tick A still mind widens the blade.
- (*) **On the Flow bar** ^dmc-q-flow
  Three small marks on the bar you already have.
- ( ) **Its own little bar** ^dmc-q-own-bar
  Easier to read, one more thing on screen.
- ( ) **Skip stillness** ^dmc-q-no-stillness
  Flow stays Darktide's only gauge.

## Bring back what broke

You had all of these. When the fight was rebuilt in December they lost their button or stopped working, and nobody noticed.

### Lost in the rebuild

- [x] **The spinning blade in Close** `S` ^dmc-back-spin
  F + right click whirls the blade in front of you. It chews up whoever is close and knocks arrows away.
  We have: The move is finished, but no key starts it.
  For us: `ArsenalClose.spin` has no caller. Call it from Close's F + click, before the guard's kick takes the click. New hand animation in both views.
  Notes:

- [x] **What each relic can do** `M` ^dmc-back-arts
  F + right click with a relic in hand: Voidreaver steps you behind someone, Echo Cleaver booms, Tidebreaker hurls you forward, Rimeclaw slams, Sunfang blasts sand, the Dreaded Blade throws soul fire, the Long Vigil digs in.
  We have: All seven are finished, but no key starts them.
  For us: `RelicWeapons.art` is only reached from `ArsenalClose`, which nothing calls. One trigger, seven checks. Each needs its own hand animation.
  Notes:

- [ ] **Guns hold you up in the air** `S` ^dmc-back-airguns
  Shoot during an air fight and you hang there a moment, and the foe stays up with you. Four shots, then you fall.
  We have: You picked this on 2 December. Today the shot does nothing extra.
  I'd pick this.
  For us: `ArsenalAirGuns.fired` returns on `!false`, and both effects are empty. Rebuild on `AirFight`'s launched foes. The rain of shots needs this first.
  Notes:

- [ ] **The mirror shade** `S` ^dmc-back-shade
  Fight well for five seconds and your shadow stands up beside you. It repeats each blow a beat later.
  We have: It's finished, but it waits for a meter that no longer exists, so it never rises.
  I'd pick this.
  For us: `DarktideMirror.tick` tests `0 >= TIER`. Read the meter again, or full Flow if the meter stays out.
  Notes:

- [ ] **The tide fists' fourth blow throws them up** `S` ^dmc-back-fists
  Three hits, and the fourth sends the foe into the air for you to follow.
  We have: The fourth blow does nothing special now.
  I'd pick this.
  For us: `DarktideMarks.afterDamage` tests `0 >= 3 + 1` over an empty block. Take the blow's number from the fight core's string and launch through `AirFight`.
  Notes:

## Arsenal, from Dante

A rift, a weapon, and a bit of showing off.

### Far: the flintlocks

- [ ] **Flip over and rain shots on them** `M` ^dmc-rain-storm
  Hold F in the air with the pair. You turn head down and spin, and void shots pour onto everything below. You sink slowly and can drift.
  We have: In the air, F charges a shot as it does on the ground.
  I'd pick this.
  For us: In Far, airborne, with the pair in both hands: replaces the charge. Shots leave both muzzles. Needs `dmc-back-airguns` for the hang.
  Notes:

- [ ] **Cross the pistols and unload** `M` ^dmc-honeycomb
  Keep shooting the same foe as fast as you can. After five quick shots the pistols cross and the rate climbs. Small foes can't move.
  We have: The pair already fires together, at one steady pace.
  For us: Counts quick shots on one target; no key. Costs feathers while it runs. Bosses aren't held.
  Notes:

- [ ] **Two guns, two foes** `M` ^dmc-twosome
  Your off hand finds the next nearest foe and shoots that one while you aim at yours.
  We have: Both pistols fire where you look.
  For us: Off hand picks the nearest hostile in front or to the sides within range; none there, it fires where you aim. Never aims at friends or villagers.
  Notes:

- [ ] **Spin and shoot all round you** `S` ^dmc-fireworks
  Shoot in the middle of a side or back dodge. One turn, a shot every way, and everyone close is thrown back.
  We have: A shot in a dodge is just a shot.
  For us: Listen on `Dodge.onDodge`, then a shot within the dodge.
  Notes:

- [ ] **Slide in and fire point blank** `S` ^dmc-gun-stinger
  Shoot out of a forward dash. It goes off as you reach them and throws them back hard.
  We have: A dash into someone only carries a blade blow.
  For us: The gun's answer to `ArsenalFootwork.riftLunge`; `DashBlow` starts from a stroke, so the shot needs its own hook.
  Notes:

- [ ] **Cannonballs that burst overhead** `S` ^dmc-cluster
  Hold Sneak as you let X go. The balls fly high and break apart, and small blasts fall over a wide patch.
  We have: Cannon Battery fires straight at your crosshair.
  For us: A second flight for `ArsenalCannons`' balls. Follows the same block-breaking rules as the plain shot.
  Notes:

### Close: the blade

- [x] **Throw the blade and leave it spinning** `M` ^dmc-round-trip
  F + left click throws it. It hangs where it hits, spinning and cutting, then comes back through a rift. Press again to call it home early. Your hands are free for the pistols.
  We have: Only Sunfang was ever meant to spin like this, and its throw has lost its button too.
  For us: Give every blade Sunfang's hang (`RelicWeapons.throwSunfang`, `ArsenalClose.tap`, `throwsOnTap` ends in `&& false`). Your own weapon must never be lost: it comes home on death, logout and unloaded land.
  Notes:

- [ ] **A cut that runs along the ground** `M` ^dmc-drive
  Hold a swing to full and let go. A wave of rift light runs out through everyone in a line. Swing twice more for two smaller ones.
  We have: A held swing hits harder, but only as far as the blade.
  I'd pick this.
  For us: Off a full charge in Close. Stops at walls, breaks no blocks.
  Notes:

- [ ] **A storm of stabs after the lunge** `M` ^dmc-million-stab
  Keep clicking as a forward dash lands. Stab after stab, then one heavy one that throws them off.
  We have: The rift lunge lands one blow.
  For us: Start from `ChronoDashFlurry`, which does this for Chrono. Each stab is a real stroke of the core.
  Notes:

- [ ] **A long dance of cuts** `L` ^dmc-dance-macabre
  Keep swinging past the end of your string: eight more cuts, steps and turns, then a swing that sends them up. A dodge or rift step breaks out any time.
  We have: Every weapon's string ends and starts again.
  For us: Asks for a high meter if the meter comes back. Fine to build for swords first, then the rest.
  Notes:

- [ ] **The air slam tears open a rift** `S` ^dmc-helm-breaker
  Slam down from the air in Close and a rift opens where you land, throwing everyone near back up.
  We have: Everyone's slam already hits all round. This only adds the pop.
  For us: On `AirFight`'s plunge landing. I'd leave it out: the slam is most of this.
  Notes:

- [ ] **An uppercut that takes you both up** `M` ^dmc-real-impact
  Bare hands or the glass gauntlet: hold a blow to full. It hits several times and carries you both up in a burst of void.
  We have: A held punch hits once.
  For us: Bosses and anything too big are hit but not carried.
  Notes:

### Footwork: getting around

- [ ] **The rift step cuts any move short** `S` ^dmc-air-trick-cancel
  F works even while a swing is finishing, so you can go straight after someone you just knocked away.
  We have: You have to wait for the swing to end.
  I'd pick this.
  For us: Let `ArsenalFootwork.step` end a stroke's recovery. The live part of a swing still can't be skipped.
  Notes:

- [ ] **Kick straight up off a wall** `S` ^dmc-wall-hike
  Jump at a wall and press Jump again. You shoot straight up, once, until you land or step off a head.
  We have: Freerunner's second rank kicks you away from a wall. Nothing sends you up it.
  I'd pick this.
  For us: In Footwork, no perk needed; reuse `Freerun`'s wall check so the two don't both fire.
  Notes:

- [ ] **A second air dash, through a rift** `S` ^dmc-sky-star
  Dodge twice in one jump. Each dash slips through a small rift, and nothing touches you inside it.
  We have: One air dash a jump, and you can be hit in it.
  For us: Raise the dash count for Footwork in `Dodge`. The untouchable part is only the ticks inside the rift.
  Notes:

- [ ] **Vault over someone mid-dash** `S` ^dmc-mustang
  Dash straight into a foe and roll over their shoulders to land behind them.
  We have: You can step off a head in the air. On the ground you run into them.
  For us: Ground dash only, foes up to about your own size.
  Notes:

### Guard: paying it back

- [ ] **A counter that waits for the blow** `M` ^dmc-royal-revenge
  Back + F spends what you've stored to stand ready. The next blow stops dead and is answered with a rift cut by itself.
  We have: Sending it back needs Sneak + F at the very moment you're hit.
  For us: Easier than the timed release, so it gives back less. Lasts two seconds.
  Notes:

- [ ] **A block in the air holds you up** `S` ^dmc-air-guard
  Block or parry in the air and you stop falling for a moment.
  We have: The rift arms block in the air, but you keep dropping.
  For us: Up to three times till you land.
  Notes:

- [ ] **Rift plates when the store is full** `M` ^dmc-dreadnaught
  With a full store, keep Sneak + F held. Dark plates close over you: nothing knocks you back, and blows do far less until the store runs out.
  We have: The store only ever goes back out as one hit.
  For us: A tap stays the timed release; the plates come after it has met nothing. The store holds 40 damage.
  Notes:

### The rift takes over

- [ ] **Burst into the rift** `L` ^dmc-devil-trigger
  Rifts open behind you like wings. You heal, hit and shoot faster, and every stance's move gets stronger. Then it closes.
  We have: No form of any kind.
  For us: Suggested key: F + C, to be checked against the keys table first. Needs a look in first person too: the edges of the wings and your hands.
  Notes:

- [ ] **A free taste at the top of the meter** `S` ^dmc-quad-s
  Over 90% you can burst for four seconds and lose nothing.
  For us: Needs Burst into the rift and the meter.
  Notes:

- [ ] **The blades follow your stance** `M` ^dmc-swords-formation
  They stay out when you switch. In Close they cut after each swing, in Far they shoot things down, in Footwork they give one more step, in Guard they hang in front of you.
  We have: You ruled that the blades belong to Far. Tick this only if you want to change that.
  For us: Changes the 2026-12-05 ruling, so it needs a new line in Decisions.
  Notes:

- [ ] **Beams from the rift wings** `L` ^dmc-luce
  While burst, hold C and beams of void sweep out behind you and across the field.
  For us: Needs Burst into the rift. Decide what C does to Hundred Blades while burst.
  Notes:

- [ ] **Open a rift inside one foe** `L` ^dmc-demolition
  While burst, grab someone, open a rift inside them, and they come apart. Bosses take one huge hit instead.
  For us: Needs Burst into the rift. Players get the boss's version.
  Notes:

## Darktide, from Vergil

Still water, then one cut.

### Katana and stillness

- [ ] **A cut from across the room** `M` ^dmc-dt-sheath-cut
  Hold left click, and let go just as the blade glints. A ball of ink cuts opens on your target, however far. Catch the next glint for a second, and a third.
  We have: Holding left click is Dark Strike. Let go at any other time and it still is.
  I'd pick this.
  For us: On `DarktideMoves.releaseStrike`. Needs a clear glint and sound, since the whole move is timing.
  Notes:

- [ ] **A still mind widens the blade** `M` ^dmc-dt-stillness
  Walk instead of sprinting, parry cleanly and don't miss. Three steps of calm, each with more reach and deeper ink marks. Getting hit costs you one.
  We have: Flow comes from water, the dark and parries. Nothing rewards being calm.
  I'd pick this.
  For us: Tide reach (`DarktideFlow.tideReach`) multiplies already: cap the two together.
  Notes:

- [ ] **Stillwater cuts everyone at once** `L` ^dmc-dt-world-cut
  At full Flow, keep B held past full. The water goes still. Then everyone in it is cut in the same instant, as you sheathe.
  We have: Stillwater rises under each foe in turn.
  For us: Same `DarktideGedan` field, one landing. Marked foes still burst.
  Notes:

- [ ] **A drill of dark water** `M` ^dmc-dt-deep-stinger
  Hold the thrust that comes out of a dash. It turns into a spinning drill that bores through a line of foes and drags them along.
  We have: The Ebb thrust passes through up to three foes, one at a time.
  For us: Only with the Maelstrom's trident or at full stillness. Grows out of `DarktideEbb`.
  Notes:

### Steps and needles

- [ ] **Step straight up, or straight down** `S` ^dmc-dt-trick-up-down
  R while looking straight up pulls you up out of a splash. R while looking down in the air drops you into a pool.
  We have: Undertow needs a foe, water or a shadow to go to.
  I'd pick this.
  For us: Extra answers in `DarktideMoves.undertow` when it would have said there's no shadow. Shift + R stays Geyser.
  Notes:

- [ ] **A downpour that pins them** `M` ^dmc-dt-rain-needles
  Sneak + X where you aim. A black sheet of water opens overhead and needles fall, slowing and pinning whoever is under it.
  We have: X fires needles straight, or rings them round you.
  For us: `DarktideNeedles.key` doesn't look at Sneak today.
  Notes:

- [ ] **A ring of needles round the foe** `S` ^dmc-dt-storm-needles
  Tap X twice. Needles hang round your target for a beat, then all drive in. If they're in the air, it pops them higher.
  We have: The ring only goes round you.
  For us: The first tap still fires its volley; the second within half a second makes the ring.
  Notes:

### Tide fists and the shade

- [ ] **A diving kick** `S` ^dmc-dt-starfall
  With the tide fists, look down in the air and attack. You dive in at an angle and bounce off them, still in the air.
  We have: Sneak + attack slams straight down.
  For us: Slam stays on Sneak + attack.
  Notes:

- [ ] **A wheel of kicks** `M` ^dmc-dt-wheel-kick
  Attack out of a dash with the tide fists and you spin in a wheel of kicks, taking light foes along. Hold the launch for a second kick that lifts you both higher.
  We have: The fists have no dash move of their own.
  For us: Through `DashBlow`, like the katana's Ebb thrust.
  Notes:

- [ ] **Shatter the ground** `L` ^dmc-dt-earth-shatter
  Slam down with the tide fists at high Flow. Pillars of black water burst up all round you.
  We have: The slam is the same for every weapon.
  For us: On `AirFight`'s plunge landing. Water is only for show: no blocks placed or broken.
  Notes:

- [ ] **Choose the shade's beat** `S` ^dmc-dt-mirror-pace
  On the ] wheel: with you, just behind you, or half a second late to catch whoever dodged.
  We have: One fixed delay.
  For us: Needs the shade back first. `DarktideMirror.DELAY`.
  Notes:

## Already ours, so not listed

**Arsenal:** Four stances, each with its flash and shout. A pair of void flintlocks that never run dry in Far. Charged shots that go off like TNT. The rift step, the back step and three quick dodges. The rift lunge out of a dash. Rift arms that store blows and send them back. Attendant Blades, their formations and orders. Handing a weapon to a friend through a rift.

**Darktide:** Katana, knives and tide fists on the Tab wheel. Ink marks, burst with F + left click. Stillwater, and marked foes bursting in it. Undertow to a foe's face, back or over its head. The Ebb thrust, three foes in a row. Water needles, fired or ringed round you. The Maelstrom, and the trident after it.

**Everyone:** Throwing a foe up and following. Air cuts, the slam, and stepping off heads. The taunt on ].

## For the session that builds this

Don't start before Andy has picked: `status: picked`.

**Being built somewhere else, so leave it alone:** the Arsenal's off hand turning to void when it guards, or a portal opening on the shield's face where the blow lands (Andy, 2026-12-31), and the left flintlock showing in first person. Both come from the PC session that makes the films. Look for their PRs with `python3 tools/branches.py --find arsenal` before touching `ArsenalGuard`, `GuardView` or `TwinGunsClient`.

**Order:** Bring back what broke, then the meter if it's picked, then the small rows, then the rest. If a ticked row can't be built, name it and why.

**Every move needs:**
- Hands and body animated in first person and third person. A move that only shows an effect isn't done.
- Its key added to the table in `docs/StylishCombat-Plan.md` and to the power's own key text, and checked against what's there first (`powers-keys` skill).
- To work in combat mode, where F is the guard and clicks belong to the fight core (`fight/`).
- Our own name, look and sound. Rift and void for Arsenal, ink and dark water for Darktide.
- `docs/Craft-Guide.md` read first, and a change note in `changes/powers/`.

**Player text that's out of date:** Hundred Blades and the Rift Seal still say they wait for 90% Flourish. `HundredBlades.cast` checks only the cooldown. Fix the words or the rule, whichever Andy's answer about the meter calls for.

**Where the old meter is:** `combat/Flourish.java` and `FlourishHud.java` in the history before 28071447cb (#4118). The powers' `flourish(player, tier)` payouts are still there, called only by tests. The other powers' `flourishScale` multiplies by 0.

## Left out of this list

The games' names, characters, rank words, sounds and looks. Dante's joke weapons (the motorcycle, the hat, the guitar). Nero's arm: say if you want a list for that too.
