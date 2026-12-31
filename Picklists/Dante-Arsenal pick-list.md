---
type: picklist
source: Dante and Vergil's moves in Devil May Cry 3 to 5 (styles, guns, blades, guard, demon forms), for Pocket Arsenal and Darktide
url: none (from what's known of the games)
licence: Capcom, all rights reserved · verdict: ideas only, our own names, looks and sounds (as you ruled for stylish combat, 2026-12-02)
status: waiting-for-picks
created: 2026-12-31
tags: [inbox, picklist, arsenal, darktide, combat, stylish-combat]
---

# Dante & Vergil's moves for Arsenal and Darktide pick-list

Dante's moves that Pocket Arsenal doesn't have yet, and Vergil's moves that Darktide doesn't have yet, checked against the pack (Powers 0.41.62) and the stylish combat picks you made on 2026-12-02. Ideas only: every name below is ours and can change, and nothing uses the games' names, rank words, sounds or art. Nothing here is built yet.

Sizes: S is small, M is a normal pull request, L is several.

## Questions

### Where do Arsenal's new moves go on the keys? ^dmc-q-input
Each stance already has its move on F, and Close uses F + left and F + right click.
- (*) **F again, changed by where you are and which way you push** ^dmc-q-dir-f
  F in the air, forward + F and back + F each do something different, as Dante's moves do. No new keys to learn.
- ( ) **One new key for the stance specials** ^dmc-q-newkey
  F stays as it is. The new moves all go on one key you can rebind.
- ( ) **In the air on F, on the ground with a direction** ^dmc-q-mix
  F in the air with the flintlocks is always the rain of shots. On the ground you push a direction with F.

### Who gets Arsenal's flintlock moves? ^dmc-q-flintlock
Today every Arsenal pulls the pair of void flintlocks in the Far stance. The Void Arsenal hits harder with them.
- (*) **Every Arsenal, in the Far stance** ^dmc-q-any-far
  Hold the pair in Far and the moves are there. The Void Arsenal keeps its extra damage and darker look.
- ( ) **Only the Void Arsenal** ^dmc-q-void-only
  The gun moves become part of what corruption gives you.

### Should Arsenal have a form it bursts into? ^dmc-q-dt
Dante turns into a demon for a while. Today a high meter only makes Arsenal's waits shorter, and opens the ultimates over 90%.
- (*) **Yes, for a short time, paid for with the meter** ^dmc-q-overdrive
  Rifts open behind you like wings, you heal, and you hit faster. Hundred Blades and the Rift Seal stay as they are.
- ( ) **No form, but a higher meter makes the stances stronger** ^dmc-q-passive
  Nothing to switch on. Your moves just get better as the meter climbs.
- ( ) **Neither** ^dmc-q-no-dt
  Arsenal stays about weapons and stances. The rows under The rift takes over drop out.

### How should Darktide's stillness bonus work with Flow? ^dmc-q-stillness
Vergil's Concentration rewards walking calmly, parrying and not missing. Darktide already has Flow and the Flourish meter.
- (*) **Built into Flow (no extra bar on screen)** ^dmc-q-flow
  Keeps the HUD clean: calm footwork and clean parries build a three-step edge that widens cuts and deepens ink marks.
- ( ) **Its own small three-step bar beside Flow** ^dmc-q-own-bar
  Shows the three steps clearly so you can see when you're at full stillness.
- ( ) **Skip stillness — keep Flow as Darktide's only meter** ^dmc-q-no-stillness
  Drops the stillness row and leaves Flow and Flourish as they are.

## Arsenal (from Dante)

### Far: the flintlocks
What two pistols can do besides shoot straight.

- [ ] **Spin upside down and rain shots on them** `M` ^dmc-rain-storm
  In DMC: Rain Storm. Dante flips over in the air and fires straight down as he spins.
  We have: The pair of void flintlocks in Far, which never run dry there.
  I'd pick this: Your own example, and the move people remember.
  For us: In the air with the pair, hold F. You turn head down, spin, and a ring of void shots pours down on everything under you. You fall slowly and can drift a little.
  Notes:

- [ ] **Cross the pistols and unload into one foe** `M` ^dmc-honeycomb
  In DMC: Honeycomb Fire.
  We have: Charged shots in Far (hold to charge, a full one goes off like TNT).
  For us: Forward + F on the ground. Shots as fast as you can tap, all into the one in front of you. Small foes can't move while it lasts. Costs feathers as it goes.
  Notes:

- [ ] **Shoot two foes at once** `M` ^dmc-twosome
  In DMC: Twosome Time. One gun points ahead, the other at someone beside or behind.
  We have: Firing two guns together, one from each hand.
  For us: With the pair out in Far, the off hand finds the nearest other foe and shoots it while you aim at your own.
  Notes:

- [ ] **Spin and shoot all round you** `S` ^dmc-fireworks
  In DMC: Fireworks.
  We have: Nothing that clears a crowd with guns.
  For us: One quick turn on the spot, a shot every way, and everyone close gets pushed back.
  Notes:

- [ ] **Slide in and shoot from point blank** `S` ^dmc-gun-stinger
  In DMC: Gun Stinger.
  We have: The rift lunge, a blow out of a forward dash. With a gun in hand it does nothing special.
  For us: Dash forward with a gun and the shot goes off as you reach them, throwing them back hard.
  Notes:

- [ ] **Cannons that burst over their heads** `S` ^dmc-cluster
  In DMC: Cluster Bomb, from his rocket launcher.
  We have: Cannon Battery (hold X, let go to fire).
  For us: Sneak as you let go and the balls go high and break apart overhead, so small bursts fall over a wide patch.
  Notes:

### Close: the blade
Sword moves that reach further or hit more times.

- [ ] **A cut that flies along the ground** `M` ^dmc-drive
  In DMC: Drive and Over Drive.
  We have: Arsenal hits from range only by sending weapons through rifts (Barrage, Blade Storm) or throwing them.
  I'd pick this: It gives Close something to do at a distance.
  For us: Hold the swing, let go, and a wave of rift light runs along the ground through everyone in a line. Swing again as it leaves for two smaller waves after it.
  Notes:

- [ ] **A storm of stabs after the lunge** `M` ^dmc-million-stab
  In DMC: Million Stab, after Stinger.
  We have: The rift lunge, and Chrono's flurry out of a dash to copy from.
  For us: Keep tapping attack as the lunge lands. Stab after stab keeps them where they are, then one last heavy one throws them off.
  Notes:

- [ ] **Throw the blade and let it spin there** `M` ^dmc-round-trip
  In DMC: Round Trip. The sword hangs spinning in the enemy while Dante shoots.
  We have: Sunfang's spinning throw, the Q throw, and calling relics home. F + left click is meant to throw any blade in Close, but today it only throws Sunfang.
  I'd pick this: It fixes what F + left click should already do, and leaves your hands free for the flintlocks.
  For us: F + left click throws the blade. It stops in the air, spins and cuts whatever is close for a few seconds, then comes back through a rift.
  Notes:

- [ ] **A long string of cuts with a big finish** `L` ^dmc-dance-macabre
  In DMC: Dance Macabre.
  We have: The fight core's strings, the meter that climbs when you vary your blows.
  For us: Forward + F + attack in Close. Eight or so cuts, steps and turns, ending in a swing that sends them up. A rift step or a dodge breaks out of it at any point.
  Notes:

- [ ] **The air slam opens a rift** `S` ^dmc-helm-breaker
  In DMC: Helm Breaker.
  We have: Everyone's plunge (Sneak + attack in the air) already dives and slams in a shockwave.
  I'd leave it: The slam is most of this already. It only adds a pop that throws foes back up.
  For us: In Close, a rift tears open where you land and throws everyone near up for more.
  Notes:

- [ ] **An uppercut that takes you both up** `M` ^dmc-real-impact
  In DMC: Real Impact, with his gauntlets.
  We have: The glass gauntlet, and held blows that charge.
  For us: In Close, with bare hands or the glass gauntlet, a fully held blow hits several times and carries you and the foe up together with a burst of void.
  Notes:

### Footwork: getting around
Ways to move that Dante has and Arsenal doesn't.

- [ ] **A second air dash through a rift** `S` ^dmc-sky-star
  In DMC: Sky Star.
  We have: One air dash a jump for everyone in combat mode, and Footwork's three quick dodges.
  For us: In Footwork you get two air dashes a jump, each through a small rift, and nothing can hit you while you're in one.
  Notes:

- [ ] **Vault over a foe mid-dash** `S` ^dmc-mustang
  In DMC: Mustang.
  We have: Stepping off a foe's head in the air, and the web slingers' vaults over blocks.
  For us: Dash straight into someone in Footwork and you go over their shoulders and land behind them.
  Notes:

- [ ] **Kick off a wall to go up** `S` ^dmc-wall-hike
  In DMC: Wall Hike.
  We have: Wall runs and parkour for web slingers. Nothing for Arsenal.
  I'd pick this: It gets you in the air for the rain of shots without needing a foe to launch.
  For us: Run or dash into a wall in Footwork and you kick off it straight up. Once, till you touch the ground or step off a head.
  Notes:

- [ ] **The rift step cuts any move short** `S` ^dmc-air-trick-cancel
  In DMC: canceling a move into Air Trick.
  We have: The rift step over a foe's head, once till you land.
  I'd pick this: Small, and it's what makes the stances feel like one fight.
  For us: F in Footwork works even while a swing, a spin or a cannon kick is still finishing, so you can follow someone you just knocked away.
  Notes:

### Guard: blocking and paying back
More from the rift arms.

- [ ] **A counter that waits for the blow** `M` ^dmc-royal-revenge
  In DMC: Royal Revenge.
  We have: The rift arms, which keep what they block. The release sends it back, but only if you press it as the blow lands.
  For us: Back + F spends what you've kept to stand ready. The next blow that comes is stopped and answered with a rift cut on its own. Easier than the release, but it costs the store.
  Notes:

- [ ] **Blocking in the air holds you up** `S` ^dmc-air-guard
  In DMC: Royal Guard in the air.
  We have: The rift arms already block in the air, but you keep falling.
  For us: A block or parry in the air stops your fall for a moment, so you can keep fighting up there.
  Notes:

- [ ] **Rift plate when the store is full** `M` ^dmc-dreadnaught
  In DMC: Dreadnaught.
  We have: The store of blocked damage, 40 at most.
  For us: With a full store, hold Sneak + F. Dark plates close over you for a few seconds: nothing knocks you back or makes you flinch, and blows do much less. The store drains while it lasts.
  Notes:

### The rift takes over
A form to burst into, and what it opens. These drop out if you answer Neither above.

- [ ] **Burst into the rift** `L` ^dmc-devil-trigger
  In DMC: Devil Trigger.
  We have: The meter, which shortens Arsenal's waits and opens the ultimates over 90%.
  For us: Spend the meter to burst into rift light for a while: rifts open behind you like wings, you heal, you hit and shoot faster, and every stance's move gets stronger.
  Notes:

- [ ] **A free burst at the top of the meter** `S` ^dmc-quad-s
  In DMC: Quadruple S.
  Needs: Burst into the rift.
  For us: Over 90%, you can burst for four seconds and drop back out without losing any meter.
  Notes:

- [ ] **The blades follow your stance** `M` ^dmc-swords-formation
  In DMC: Swords Formation.
  We have: The attendant blades, which you ruled are Far's only (Sneak + F).
  For us: The blades stay out when you switch stance and change what they do: in Close they cut after each swing, in Far they shoot down what's thrown at you, in Footwork they give you an extra step, and in Guard they hang in front of you as a shield. This changes your ruling, so only tick it if you want that.
  Notes:

- [ ] **Beams from the rift wings** `L` ^dmc-luce
  In DMC: one of his last-form moves.
  Needs: Burst into the rift.
  For us: While burst, hold the ultimate key and beams of void sweep out of the wings behind you.
  Notes:

- [ ] **Tear one foe open from inside** `L` ^dmc-demolition
  In DMC: another of his last-form moves.
  Needs: Burst into the rift.
  For us: While burst, grab one foe, open a rift inside it, and it bursts. Bosses take a huge hit instead.
  Notes:

## Darktide (from Vergil)

### Katana & stillness
Precision cuts, timing, and calm footwork.

- [ ] **Timed sheath cut, chained up to three** `M` ^dmc-dt-sheath-cut
  In DMC: Judgement Cut, and chaining three Perfect Judgement Cuts back to back.
  We have: Dark Strike (held R overhead) and ink marks that open when you raise your guard. Nothing that cuts a foe at range on a timed release.
  I'd pick this: Vergil's signature move, and it fits Darktide's timing feel better than anything else.
  For us: Hold a katana strike and let go on the glint as the blade meets the sheath: a sphere of ink cuts opens right on your target from across the room. Catch the next glint twice more to chain up to three.
  Notes:

- [ ] **Stillwater cuts the whole field at once** `L` ^dmc-dt-world-cut
  In DMC: Judgement Cut End.
  We have: Gedan: Stillwater (hold X, sink, slash each foe one after another).
  For us: At high meter and full Flow with a katana, holding X past full stills the water in the field for a beat, then shatters it—every foe inside is cut all at once in a storm of ink lines as you sheathe.
  Notes:

- [ ] **A still mind widens the blade** `M` ^dmc-dt-stillness
  In DMC: Vergil's Concentration gauge.
  We have: Flow (rises in water, in the dark, and on parries) and the Flourish meter. Neither rewards calm, unhurried movement.
  I'd pick this: Gives Darktide its own rhythm, distinct from Arsenal's rush.
  For us: Three steps of stillness: walking instead of sprinting, parrying cleanly and not missing swings widens your katana's reach and makes your ink marks hit harder. Getting hit or whiffing drops a step.
  Notes:

- [ ] **Corkscrew water drill through a line** `M` ^dmc-dt-deep-stinger
  In DMC: Deep Stinger (Mirage Edge spinning thrust).
  We have: The Ebb thrust (passes through up to three foes) and Riptide Dash on knives.
  For us: In Maelstrom mode (or at full stillness), holding the Ebb thrust turns it into a spinning drill of dark water that bores through a line of enemies and drags them along.
  Notes:

### Dark water steps & needles
Moving through the water and shaping the needles.

- [ ] **Step straight up, or drop back down** `S` ^dmc-dt-trick-up-down
  In DMC: Trick Up and Trick Down.
  We have: Undertow's step to a foe (face, behind, or over its head from the air). No quick upward hop or downward escape without a target.
  I'd pick this: Small, and it gives Darktide a clean way into and out of air fights.
  For us: Jump + V pulls you straight up out of a splash of dark water; Back + Sneak + V drops you straight down and back into a pool, out of reach.
  Notes:

- [ ] **Downpour of needles that pins them** `M` ^dmc-dt-rain-needles
  In DMC: Heavy Rain Swords.
  We have: Water needles (Sneak + X) as a straight volley or a ring round you.
  For us: Sneak + Back + X opens a dark sheet of water over the spot you aim at and drops a heavy rain of needles that slows and pins everyone under it for a few seconds.
  Notes:

- [ ] **Ring of needles round the foe** `S` ^dmc-dt-storm-needles
  In DMC: Storm Swords.
  We have: Water needles round yourself, and Arsenal's Closing Ring on Attendant Blades.
  For us: Sneak + Forward + X rings your locked target with dark needles that hang a moment, then all drive inward together—or pop them higher if they're already in the air.
  Notes:

### Tide fists & mirror shade
Fleshing out Darktide's third arm and its shadow copy.

- [ ] **Angled dive kick with the tide fists** `S` ^dmc-dt-starfall
  In DMC: Starfall (Beowulf dive kick).
  We have: The tide fists (Tide Arms' third set), whose fourth ground blow launches, and everyone's straight-down plunge.
  For us: Attacking while looking down in the air with the tide fists sends you into a fast angled dive kick trailing dark water, bouncing off the foe on hit so you stay in the air.
  Notes:

- [ ] **Spinning wheel of kicks, and a double rising kick** `M` ^dmc-dt-wheel-kick
  In DMC: Lunar Phase and Rising Sun.
  We have: Tide fists only add a launcher on the fourth blow of a ground string.
  For us: Forward + attack with the tide fists spins you in a tight wheel of kicks that carries light foes along; holding the launcher adds a second rising kick that takes you both higher.
  Notes:

- [ ] **Shatter the ground with the tide fists** `L` ^dmc-dt-earth-shatter
  In DMC: Hell on Earth.
  We have: Dark Strike (held R punch up to 10 damage) and Maelstrom's dome.
  For us: At high Flow (or in Maelstrom mode), fully charging R with the tide fists drives your fist into the ground, sending a pillar of black water and ink shockwaves up through everything around you.
  Notes:

- [ ] **Set the mirror shade's pace** `S` ^dmc-dt-mirror-pace
  In DMC: Adjusting Doppelganger's delay (haste, normal, slow).
  We have: The mirror shade, which always replays your blows at one fixed delay once your meter stays high.
  For us: Toggle the shade on the ] wheel between matching your beat, trailing half a second behind to catch foes trying to move, or rushing a step ahead.
  Notes:

## Already ours, so not listed

**Arsenal (from Dante):** Four stances (Close, Far, Footwork, Guard) with flash and hail. Twin void flintlocks, infinite ammo in Far, and charged TNT shots. F + right click spinning blade (Prop Shredder). Rift step over a foe's head, back step, three quick dodges, and rift lunge out of a dash. Rift arms guard, stored release, and the red sliver. Attendant blades, their ring and their orders. The 4-slot rift rack and string-keeping swaps.

**Darktide (from Vergil):** Three Tide Arms (katana, twin knives, tide fists) swapping mid-string on Sneak + C. Ink marks on katana hits that open when you raise your guard to sheathe. Gedan: Stillwater's field and murky bursts. Undertow's step to a foe (face, behind, or over its head). The Ebb thrust chaining through up to three foes. Water needles (volley and ring round you). The mirror shade at the top two meter tiers. Maelstrom's dome and extendable enchanted trident mode.

**Shared:** The Flourish meter (Keen to Legendary), the taunt on ], air combos (launch, air slashes, plunge, stepping off heads), blade lock, weapon hand-off, and Undertow stepping out of an ally's rifts.

## What happens unless Andy says otherwise

- I fix Arsenal's guns in the air, which you picked on 2026-12-02 (a shot in an air combo holds you up and keeps the foe up). Since the fight was rebuilt it does nothing. The rain of shots needs it.
- Every move gets our own name, a rift/void look for Arsenal or ink/dark-water look for Darktide, and our own sounds.
- Keys go in the stylish combat plan's table, and nothing takes a key another move already uses.
- Smallest first. Reason only.

## Left out of this list

Every Devil May Cry name, character, rank word, sound and look. Dante's novelty weapons as standalone items (the motorcycle, the hat, the ice nunchaku, the guitar, the rocket launcher): the rift already gives Arsenal whatever weapon comes, so only their moves are above. Nero's mechanical arm: say if you want a list for that too.
