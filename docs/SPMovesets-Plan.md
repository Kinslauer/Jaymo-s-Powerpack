# Plan: SPMovesets' movesets, reworked into our powers and classes

From Andy's two pick lists (vault `Picklists/SPMovesets Gravity pick-list.md`, 21 rows, and
`Picklists/SPMovesets other fruits pick-list.md`, 94 rows; decisions in `Decisions.md`, 2026-12-06). SPMovesets is All
Rights Reserved: **ideas only**. No code, art, sounds or names from it, and none of Trafalgar Law's (One Piece) either:
we take mechanics, never names or looks.

Class names below are real (read from the code on 2026-12-06). Keys: R, G, V, B = abilities 1-4, C = ultimate, Z = mode.
X is not a core key: each power reads it on the client and sends its own packet (Arsenal, Xenoform, Smoke, Cryo,
Resonance do; Gravity and Chrono have none). Keys marked **(proposed)** are free by reading the code; each track checks
again with a build before it ships. Player-facing text goes in `lang/parts/<power>.json` (Powers) or
`kingdoms/.../lang/parts/*.json` (Kingdoms). `K/` = `kingdoms/src/main/java/com/jaymoskingdoms/`.

Work is split into tracks that don't share files. Run two at a time, one Powers track beside one Kingdoms track (see
*Order*). The open questions at the end block only the rows they name.

---

## Track 1: Gravity (21 rows)

Files: `power/gravity/*`, `mortal/AirCombo.java`, client `power/gravity/*`.

### 1.1 Weightlessness: the crowd floats (sp-float), B tap while Weightless
**Decided** (Andy): B tapped while you're Weightless.
- Today a B tap is the force kneel in `GravityPower.releaseCrush` (the `held < CRUSH_TAP_TICKS` branch, radius
  `CRUSH_TAP_RADIUS` 5) and Weightless doesn't change it. Add a `WEIGHTLESS_ON` branch there.
- Everyone within 4.5 blocks: `modifier(target, Attributes.GRAVITY, LIFT_ID, -1.0, true)`, nudged up 1.6 blocks, held
  helpless for 30 ticks (`DarktideStatus.stun` for mobs, the Lift `HELD` stun for players), then the modifier comes off
  and they fall. Bosses aren't lifted (`GreatFoes.is`, `KingdomsCompat.shrugs`). A glyph on the ground (MagicFx).
- Mid-air the same tap is the dive (1.4), so the float is the tap with your feet on or near the ground.

### 1.2 Weight: Gravity's air-combo slam (sp-weight)
**Decided** (Andy): any melee hit from a Gravity user, on a foe off the ground, slams it down; "this should become the
air combo slam for gravity".
- `AirCombo.blow` (AFTER_DAMAGE on player attacks) only slams a foe in `UP` (launched by you) while you sneak. Add a
  branch before the `UP` check: the attacker has Gravity and the target `!onGround()` (1 block or more up, or floating
  from 1.1). No sneak, no launch needed.
- The slam itself is Lift's: take the slam out of `GravityPower.grip` (lines ~1183-1223) into a static
  `GravityPower.slam(player, target, aerial)` that adds to `SLAMS` (now private), so the bury and debris of
  `tickSlams` come with it. Landing damage 6 and 60% within 1.8 blocks, skipping `AirCombo.spared`.
- For a Gravity user this replaces AirCombo's own slam (the sneaking blow keeps working the same way).

### 1.3 Lift-and-slam on everyone near (sp-liftslam), G while Weightless (proposed)
- G while Weightless is free (`well()` doesn't branch on it). Everyone within 5 blocks is hauled up (the slam's rise,
  `SLAM_RISE_*`) and driven down through the new `slam()` helper, one `Slam` each in `SLAMS`.
- `GravitySkyfall` is the whole-area version to read for the rise.

### 1.4 Boost: bursts of flight (sp-boost), Jump in mid-air while Weightless (proposed)
- Each Jump press in mid-air while Weightless throws you the way you look: `GravityForward`'s acceleration for a few
  ticks (not its head-first fall), sent with `WebNet.Nudge` as `wellLaunch` does. Three bursts, then you have to land.
- Client side is needed to read the jump (as `EnemyStepClient` does).

### 1.5 Dive into a crater that drags them in (sp-dive), B tap in mid-air while Weightless
**Decided** (Andy's note): "a final b tap sends you crashing".
- Straight down at `GravityCometRam` speeds, ending in a small crater (`GravityPicks.land`'s `BlockCluster.crater`,
  `GroundCracks`, `Shakes`; `GravityMeteorCrater` is too big) and a 2-second pull toward its middle, written like the
  Singularity pull in `tickWell` (`SINGULARITY_PULL`). Damage from the dive's speed.

### 1.6 Hits on foes in the air do more (sp-juggle), passive
- No airborne bonus exists anywhere. Add it in `AirCombo.blow` (or an ALLOW_DAMAGE hook like `GravityPicks.init`):
  +20% on foes more than 1.5 blocks up, for a Gravity user.

### 1.7 Bowling-pin push (sp-bowling), upgrade of the Push and the Wave
- `GravityPush` already batters what the pushed foe passes through (`PASS_DAMAGE`, `IMPACT_*`); `GravityWave` (the cone)
  doesn't chain. Give the Wave's thrown bodies the "thrown thing hits others" code of `GravityPower.tickThrown`, so each
  one knocks over what it hits (one bounce each).

### 1.8 A well that pulls and makes them orbit (sp-orbit), double-tap G (proposed)
- The Well stopped pulling in 0.8.35 (commit a817f342d4: "no longer aimed… no pull"); no reason was recorded, so this
  is a **new move beside it**, not a change to G.
- Double-tap G (needs client double-tap handling; none exists in Gravity): a point where you aim pulls foes in and
  swings them round it on circles (`GravityOrbit` moves blocks the same way) for 4 s, then lets go.

### 1.9 Deadly Mark (sp-mark), passive on your blows
- `GravityPicks.HITS` already counts hits per attacker. Each Gravity melee hit adds a seal; at 5 a small black hole opens
  on the foe: `Lens.open(level, at, radius, ticks)` for the look, the Singularity's pull and `burst` for the damage
  (9, +20% a seal, two-thirds to those near).

### 1.10 Rock bubbles that trap and implode (sp-bubbles), a rock order
**Decided** (Andy's note): "use the rocks".
- A new order on the rock wheel (`GravityRocksScreen`, `GravityRockOrders`): the rocks close round a foe in a shell
  (the Closing ring's hold), it can't move, and the shell implodes (`GravityRocks.burst`). Needs `MIN_ROCKS` out.

### 1.11 Two planets that collide (sp-planets), sneak+G held (proposed)
- Sneak+G tap stays the travel planet (`GravityPlanets.throwPlanet`). Held 8 ticks: two chunks are torn from the ground
  (`BlockCluster.of`/`crater`), drawn toward each other, and collide in a burst (12; anyone between them crushed).
  A second tap throws the first one early.

### 1.12 Gravity Palm (sp-palm), sprint+R (proposed)
- Sprint isn't checked on R. A lunge (`GravityGutPunch`'s launch and wave ring) and a palm strike that throws.

### 1.13 Stone arms (sp-arms), a rock order
- Another order on the rock wheel: the rocks form two arms in front that pound the ground twice
  (`BlockCluster`, `GravityShockwave` lumps, `Debris.ring`). Nothing like it exists.

### 1.14 Night falls and the Moon comes down (sp-moon), the Meteor's last stage
- `GravityMeteor` (ascended C, held to charge). Held past full: a dome of night round you (a new client sky tint; a
  night dome doesn't exist), small meteors where you aim while you hold, and at the end the Moon falls on the aim
  point (a huge `GravityMeteor.fullStrike` with its own model). Kingdoms' `SunMoon` holds where the Moon is in the sky;
  the falling Moon is drawn, the real one isn't moved.

### 1.15 1 in 10: free and half cooldown (sp-quantum), passive
- Cooldowns are written in many places (`GravityCooldowns`, `cool`, `withCrush`, and each move's own `READY_AT`:
  CometRam, Forward, Planets, `PickKit`). Add one helper, `GravityPower.cost(player)`, that rolls once per move and is
  called at every cooldown and hunger site (`*_EXHAUSTION` constants).

### 1.16 No fall damage for Gravity users
**Decided** (Andy): Gravity users take no fall damage at all (a new exception to the fall-damage rule).
- A permanent `FALL_DAMAGE_MULTIPLIER -1` modifier in the `tickCount % 20` passive block of `GravityPower.tick`,
  cleared in `onLost`. Weightless, Heft and Collapse modifiers stay as they are.
- **Breaks an ascension route:** surviving a hard fall (`IS_FALL`, `damageTaken >= ASCEND_FALL`, `GravityPower.init`
  ~line 523) counts toward ascension today. See question Q2.
- Update `docs/AI-HANDBOOK.md` section 7's fall rule to name it.

### 1.17 The combos Andy gave to classes
These go in Track 14 (combos), since they need a class beside the power.

---

## Track 2: Smoke, the mist samurai (9 rows)

Files: `power/smoke/*`, client `power/smoke/*`, `combat/KatanaForms` (read only). Free by the code: sprint+R/G/V/B/X,
sneak+V, sneak+R (outside flight), C before a fate.

| Row | Key | Build on |
|---|---|---|
| ne-storm: a storm of cuts in your mist, an X that flings them | sprint+G (proposed) | `SmokeAmbush.inOwnSmoke` picks who's in your mist; new multi-cut; the fling like `SmokeJet`'s knockback |
| ne-vortex: float in a mist vortex, take less, cut/silence/slow those inside, arrows turn to mist | sneak+V (proposed) | float `SmokeVapour`; arrows `SmokeIntangibleMixin`; slow `SmokeSmother`; silence players `Powers.silenced`, mobs `ResonancePulse.interrupt`; less damage is a new ALLOW_DAMAGE hook |
| ne-dance: three crescent cuts, one hit takes all three | sprint+V (proposed) | KatanaForms' clip stepping (`swung`, `cut`, `play`) |
| ne-step: out of the mist behind the nearest foe | sneak+X at a foe | a branch in `SmokeStep.find`; the "behind" spot from `ZFighterInstantStep.spotBehind` (make it shared) |
| ne-thousand: a rush of cuts on whoever you reach | sprint+B (proposed) | `combat/DashAttack`, `combat/Pounce` |
| ne-echoes: doubles repeat your hits, then burst | sneak+G (Smoke Double, upgraded) | `SmokeDouble` (mannequin, `burst`); copies like `ChronoDecoys`; repeating hits is new |
| ne-whiteout: everything white, only you see, you cut who you choose | C before a fate (proposed) | `CryoBlizzard#STORM` + `CryoBlizzardClient` white the screen; mobs `SmokeField.blocksSight` |
| ne-passive: under half health, turn to mist (-20% taken, +50% speed) | passive | new; `SmokeVapour` for the look |
| ne-weapon: a katana: 6 s unseen = invisible, next cut crits; draw-step behind | with a katana | `SmokeAmbush.unseen` (x1.5) as the base; KatanaForms only runs for `isKatana` and `KingdomsCompat.knowsForms` |

Smoke has no blade use today. The cut moves (storm, dance, thousand) work bare-handed as mist blades and hit harder
with a katana.

---

## Track 3: Cryo (10 rows)

Files: `power/cryo/*`, client `power/cryo/*`. Free by the code: sprint+X, sneak+R, sprint+R, sneak+Z, sprint+Z, sneak+C,
sprint+C, holding V, holding B.

| Row | Key | Build on |
|---|---|---|
| no-spike: a crack to the aim point that bursts into crystals | sprint+B (Spike Line, upgraded) | `CryoSpikes.spikeLine` (11-block crack) + a crystal burst at its end |
| no-avalanche: a growing rolling snowball; press again to burst | hold B (proposed) | `xenoform/forms/GorgerRoll` (rolling, growing); `CryoPicks.ball` bursts |
| no-rush: shoot along the ground, end in a crystal fan | sprint+R (proposed) | `CryoSlide` + `CryoSlideClient`; the fan is `CryoShards.fire` |
| no-wall: a wall of crystal columns | X (Ice Wall, new look) | `CryoWall`; columns with `CryoSpikes.placeTemp`/`CryoIce` |
| no-leap: leap trailing ice, land in a crystal crown | sneak+R (proposed) | `wind/StormLanding` (leap and landing); trail `CryoIce` |
| no-icicles: hold to rain icicles at the aim, then a big spike | hold V (proposed) | `CryoPicks.icicle`/`volley`; the spike `CryoSpikes.bigSpike` |
| no-archipelago: ice clusters round you, then a giant island | sprint+X (proposed) | `CryoWrath`'s spike ring |
| no-iceage: frost freezes the field, needles grow | sneak+C (proposed) | `CryoBlizzard` (radius 16) + `CryoWrath`'s mass freeze |
| no-passive: immune to cold, faster on snow and ice, more damage to frozen foes | passive | cold immunity is Frost-born only today (`CryoPower.init` ALLOW_DAMAGE): widen to every Cryo; speed and the bonus are new (`isFullyFrozen`) |
| no-weapon: a lance whose 3rd hit freezes; thrown, it bursts and re-forms | any spear (SpearForms) in a Cryo's hands, no new item | the count from `CryoFrostbite.stacks`, the freeze `CryoFlashFreeze.encase`, the throw `CryoJavelin` |

No new item for the lance, matching Andy's "no new item" on the lightning staff.

---

## Track 4: Resonance, music made war (8 rows)

Files: `power/resonance/*`, client `power/resonance/*`. Free by the code: sprint+R/G/V/B, sneak+B, C before a fate,
sprint+C.

### 4.0 The beat
Nothing in either mod keeps musical time (`BattleRhythm` and `Tempo` are swing rhythm). Resonance's starter is already a
heartbeat ring: make it the metronome. A server beat every 12 ticks (the `WebSymbiote.beat` shape: period and window),
drawn by `ResonancePowerClient`'s ring pulse. "On the beat" = within 3 ticks of a pulse: x1.4.

| Row | Key | Build on |
|---|---|---|
| so-scale: three notes on the beat (low dash, rising cut, ground-bursting dive) | sprint+R (proposed), three presses | dash `ResonancePicks` Barrier Punch; rise `ResonancePicks.lift`; dive `wind/StormLanding` |
| so-counter: block a hit, appear behind the attacker, leap foe to foe | passive on a parry | `combat/Guard.PARRIED`, `Tempo.riposteReady`; behind from `ZFighterInstantStep.spotBehind` |
| so-chain: a chained blade: pull them, or fly to them | sprint+G (proposed) | `armory/Lash` (wrap and yank), `combat/Seize`; fly-to like Arsenal's chain pull |
| so-drum: hold to pound the ground like a taiko, let go for the crescendo | sprint+B held (proposed) | the Gauge Shriek hold pattern; each pound on the beat grows the crescendo |
| so-exit: a smoke bomb and a decoy; again to reappear behind with a cut | sneak+B (proposed) | `ChronoDecoys`/`rig/RigDecoy` for the decoy (`SmokeBomb` is Smoke's, package-private) |
| so-fireworks: a crescent leap carrying those near into a rain of bursts | sprint+V (proposed) | **MagicFx bursts, not fireworks** (`.claude/rules/magic-fx.md`: magic never uses firework flashes) |
| so-whirl: a whirl of blades and bombs rising, all bursting in the sky (ultimate) | C before a fate (proposed) | new; bursts through MagicFx |
| so-passive: every hit writes a note; at five, their score is read (+30% dealt, -25% taken) | passive | new per-foe marks (`combat/HitStreak` may help) |

---

## Track 5: Chrono, the space kit and the gold room (8 rows)

Files: `power/chrono/*`, client `power/chrono/*`. Free by the code: X (no Chrono handler), sprint+R/G/V/B, Z before
ascension.

### 5.0 The room
**Decided** (Andy): "chrono timestop should be visually represented by an opaque gold tinted 'room'". His pointer, Law's
ROOM, is the shape: a dome you open, inside which you're in charge.
- **Decided** (Andy, 2026-12-06): "the gold dome can use the spirit bomb or darktide ultimate dome, colored gold and as
  large as the time stop area". The Spirit Bomb has the world-space sphere: `client/power/zfighter/ZFighterSpirit`
  (`sphere(buffer, pose, centre, radius, colour, uShift, vShift)`, a see-through shell with scrolling energy, drawn on
  `LevelRenderEvents.COLLECT_SUBMITS`). Darktide's Maelstrom (`DarktideMaelstrom`, radius 12) has no client renderer that
  I found, so the Spirit Bomb's sphere is the one to reuse: take `sphere()` out into a shared helper and draw a
  `ChronoRoomRenderer` with it, gold (opaque shell, gold-tinted inside, clockwork lines scrolling as the Spirit Bomb's
  energy does). Today `ChronoTimeStopClient` is only a grey/blue screen tint, StasisField is server particles.
- **Its size:** the Time Stop has no area in the code: it is vanilla's server-wide tick freeze (no radius possible), and
  its only distance is `SHRUG_RANGE` 96 (how far bosses are asked whether they shrug it off). See Q8 for the number.
- The Time Stop (sneak+C) draws the room round the caster instead of the grey tint; the Sphere (si-sphere, X) is the same
  room, smaller, opened at will.

| Row | Key | Build on |
|---|---|---|
| si-sphere: open the room round you; the space moves work only inside; you see living things through walls | X (proposed) | `StasisField` (radius, `FROZEN` registry) as the sphere's server half, without the freezing; glow like `SmokeSightGlowMixin` |
| si-islands: tear four islands from the ground; they hang, to throw or drop | sprint+R in the room (proposed) | `BlockCluster.rip` (as `forms/Bulwark`); hanging like `GravityOrbit` |
| si-swap: swap with what you aim at, or swap two marked things | sprint+G in the room (proposed) | entity-entity swaps in `xenoform/forms/Mirage` (Swap) and `Duplex` (Switch) |
| si-cut: a blade of light through walls; holds who it slices, then bursts; up to three | sprint+V in the room (proposed) | the line of Knell's Sonic Boom, the hold from StasisField, the burst from `ChronoBolt` |
| si-hand: hold to grab up to six foes or islands, let go to hurl | sprint+B held in the room (proposed) | `forms/Murk` tentacles (holds 4), `arsenal/ArsenalChains` |
| si-stillness: everything in the room stops; damage is stored and lands at once (+30%) | G inside your room | StasisField's stored knockback + `ChronoTimeStop`'s banked hits (`MAX_HITS`); the +30% is new |
| si-weapon: with a claymore, hits fill a reading of the foe (4 boxes) and it falls to pieces; a lunge into a nine-cut flurry | a Chrono with a greatsword (`WeaponKind.GREATSWORD`) | health read like `forms/Cortex`; pieces `core/Dismember`; the flurry on `ChronoFlow`'s combo loop; the 4-box HUD is new |

Absolute Silence (the cuts that hang) went to Xenoform (Track 7).

---

## Track 6: Arsenal, the cosmos fruit (3 rows)

Files: `power/arsenal/*`, client `power/arsenal/*`. Free by the code: sprint+R/G/V/B, sneak+V (not corrupted), sneak+X,
sneak+C (ascended).

| Row | Key | Build on |
|---|---|---|
| ni-comet: fly as a comet; foes you pass are marked, meteors fall on them after | sprint+R (proposed) | the ram of `gravity/GravityCometRam`, steering like `ArsenalRide`; the strikes from rifts in the sky (`ArsenalDamocles`, `HundredBlades` + `ArsenalSkyRenderer`) rather than rocks: Arsenal's meteors are falling blades |
| ni-infinity: toggle; nothing touches you while it drains you | sneak+V (proposed) | no infinity mechanic exists; the warp of `ArsenalGuard` and the untouchable window of `ArsenalBlinks`; the drain from `ArsenalSeal` (hunger, then health) |
| ni-void: a sealed starry planetarium you pull everyone into; your hits pin stars that join into constellations and burst | Rift Seal (C), upgraded | `ArsenalSeal` holds who's inside but **doesn't pull anyone in** and has no renderer: add the pull-in (like `NadirGraviton`'s drag), a starry inside (`HighSkyClient`), and constellations (new: stars per hit, lines between, a burst at 7) |

---

## Track 7: Xenoform (Pyre, Nadir, Standstill)

Files: `power/xenoform/forms/{Pyre,Nadir}.java`, `forms/ultimate/Standstill.java`, `power/ember/*` (read), lang
`xenoform.json`. X is free on every form; sprint+R/G/V/B free on Pyre.

- **Pyre gets some fire-blade moves** (Andy: "pyre should get some too"). Pyre has no blade moves now (R Fire Bolt, G
  Flame Jet, V Fire Nova, B Fire Dive; sneak keys are `ember/FireKit`). Proposed: X a fire slash in three shapes
  (fissure, wall, aerial cross); sprint+R the dash through foes ending in a flame cross; sprint+V a rolling fire wheel
  (from `FireKit.ring`). Pyre's versions are its own code, not shared with the Fire Sorcerers'.
- **ni-galaxy → Nadir** (Andy: "xeno"). Nadir is already the void alien (`NadirStar`, `NadirGraviton`, `NadirGrip`).
  X (proposed): a punch with a galaxy in the fist: blocks torn up into orbit round the foe (`BlockCluster` +
  `GravityOrbit`'s orbit code), then a supernova (`GravityMeteor.fullStrike`'s blast, smaller).
- **si-silence → Standstill** (Andy: "xeno"). Standstill's C already makes a 24-block sphere where everything crawls
  and projectiles hang (`STANDSTILL_RADIUS`, `STANDSTILL_TICKS`). Add: your cuts inside hang where they were made
  (stored, like StasisField's knockback) until you close your fist (C again), then all land and the sphere shatters.

---

## Track 8: Fire Sorcerers (7 rows)

Files: `K/FireArts.java`, `K/SevenArts.java` (the `ARTS` entries), `K/ArtShapes.java`, data and lang for each art.
A new art needs: an `ElementArts.Art` entry, a case in `FireArts.cast`, `data/jaymoskingdoms/spell/sorc_<id>.json`, an
entry in `tags/spell/weapon_forms.json`, the scroll's item/model JSONs plus `tags/item/class/sorcerer.json` and
`mage.json`, and the lang lines in `parts/rpg-classes-8.json`. New arts sit on the **skill bar** (no cap in our code);
they open by Sorcerer level like the others.

| Row | Build on |
|---|---|
| py-dash: dash through foes between fire slashes, a flame cross at the end | pass-through blink of `StormArts` Bolt Step / `K/Batstep`; slashes on the imbued blade (`Spellcraft.strike`) |
| py-retribution: a perfect guard soaks the blow as heat and returns a flame cone | `PowersCompat.onParry` (K/PowersCompat ~4037) **doesn't say if the parry was perfect**: add that flag on the Powers side (`combat/Guard`, `PERFECT_TICKS`); the cone `ArtShapes.cone` |
| py-slash: one slash, three shapes (fissure, wall, aerial cross) | `ArtShapes.wave` for fissure and wall, `ArtFlights.fly` for the cross |
| py-combo: three chained slashes and a blow into the ground | `Sigils.linked` (the combo-link hook) |
| py-wheel: a rolling fire wheel, or hover and loose a saw of blades | new, on `ArtFlights` and `Fx` |
| py-serpent: Fire Serpent (ultimate) | **needs a Sorcerer ultimate**: see Q4. The coil and bite are new; dragon models in `K/dragons/`, the summon shape from `ArtSpirit` |
| py-passive: a burning foe keeps burning; stronger in your element (on fire, the Nether, hot biomes) | `SorcererElements` Scorching stacks and `ArtShapes.burn`; the biome check copies `Absorption`'s moisture-by-biome (~line 845) |

Better Combat animations are the blocker for the slashes: each needs a swing clip.

---

## Track 9: Lightning Sorcerers (8 rows)

Files: `K/LightningArts.java`, `K/StormArts.java`, `K/SevenArts.java`; and, on the Powers side, `power/wind/WindStaff`.

| Row | Build on |
|---|---|
| le-clap: shoot off like lightning over foes; every 4th chains | Bolt Step (`StormArts.stepKey`) + the leaping arcs of Arc Beam / Chain Storm; the 4th from `Sigils.linked` |
| le-spark: three bouncing shots, or a three-ring discharge | Chain Storm's arcs; `StormShock` |
| le-ultracharge: a charge leaving a trail, a jump, a meteor dive | the vampire Groundpound (`NightGifts` `night_pound`), `K/SorcererJump` |
| le-absorb: a draining electric flurry that keeps them up; hits you take feed the finisher | drain from `DeathArts` Soul Siphon, lift from Harrying Gale / Updraft |
| le-god: spark mode, blink through foes in chains of three, echoes that burst | Bolt Step chained; a held art (`HELD`, `Concentration`) for the mode |
| le-orb: Electric Orb (ultimate) | Q4 (Sorcerer ultimate) |
| le-passive: melee hits store up to 5 charges; the next art spends them | new, through `Sigils.linked` |
| le-weapon: "our quarterstaff when wielded like a wind user, no new item" | `jaymospowers:*_quarterstaff` (tag `form_staves`). `WindStaff` (Powers) checks air Sorcerers by reflection (`wind()` ~line 123): add a lightning branch to `WindStaff.wielder`, so Kingdoms needn't compile against Powers. Hits jump to the two foes beside; a lightning step of 8 blocks |

---

## Track 10: Death Sorcerers, and the bats to Blood (8 rows)

Files: `K/DeathArts.java`, `K/Necromancy.java`, `K/Thralls.java`, `K/BloodArts.java`, `K/SevenArts.java`.

| Row | Build on |
|---|---|
| da-guards: skeleton warriors and archers rise from an ink pool | `Thralls` + Necromancy raising; the pool `Fx.pool`. **A Sorcerer keeps 1 thrall** (`SORCERER_THRALLS = 1`, `MAX_THRALLS = 3`): these are timed and don't count against it |
| da-arm: a shadow arm tears out a foe's heart and drags them | `Hemomancy` Blood Grip / `BloodGrab` (drag), `spirits/HandGrip`/`SpiritHand` (seize) |
| da-traps: a graveyard of traps releasing guardians, or a blinding eye | the ground trap of `Sigils.ward`; the eye from `nightforms/NightGaze` |
| da-shadow: your shadow wakes as a specter and copies part of your blows | `creatures/Shadow` or `ArtSpirit`, mirrored through `Sigils.linked` |
| da-squad: a squad behind its banner; again to order the charge | new (`Banners` is for war claims only); the warriors are timed thralls |
| da-pact: Last Card (ultimate): a pact with a Herald | Q4; `PactArts`/`Reaper` hold today's pacts; the Herald needs a lore placement (see *Lore*) |
| da-passive: every foe dying near you feeds you | partly there: Absorption's death reserve takes nearby souls, `Reaper.dealt`, `SoulArts` banks souls. Add the heal and the mana |
| da-bats → **Blood Sorcerers** (Andy's note) | `K/BloodArts`: `creatures/BloodBat` (latch, bleed), `BatCloud`, `Batstep`; marks that burst at five are new |

---

## Track 11: the nature fruit (9 rows), blocked on Q1

Andy picked "Wild Sorcerers" on my wording, but **`WildArts` is chaos magic** (each touch a random element), not nature.
Nature lives in the Druid's `GreenArts` and the Sorcerer's restoration element. Q1 asks where it goes; the build pieces
are the same either way:

| Row | Build on |
|---|---|
| vi-goblin: a goblin companion that follows, hunts and marks, guards a spot, casts your moves | `K/DruidCat` (follows, stay/follow, targets your foes, downable, one at a time); the model from `GoblinScout`/`Goblins` |
| vi-flower: a giant flower that spins foes and heals your side | `GreenArts`' sunflower healing patch |
| vi-mushrooms: bomb mushrooms, or a fairy ring | new (the `glowwood/FairyRing*` is only worldgen) |
| vi-rootfist: a giant wooden arm punches, sweeps, grabs and slams | `spirits/HandMoves` (grab-throw, shove, hold) |
| vi-roottravel: sink and travel underground to your companion, swapping | `SoulArts` Drift (`SoulDriftMixin`) |
| vi-bamboo: a bamboo wave, or a grove that walls foes out | new; the walls like `GreenArts`' root cocoon |
| vi-titan: the companion fuses with a tree into a rideable six-block colossus (ultimate) | `ThrallRide`, `monsters/Ent`; Q4 for the ultimate slot |
| vi-passive: heal out of a fight on grass and leaves, stronger with a friend near | new |
| vi-weapon: a living staff that drops healing flowers, a furrow of roots that traps | a staff (`form_staves`) in the right hands, no new item, like the lightning staff; roots from `GreenArts` ivy |

---

## Track 12: Paladins (8 rows)

Files: `K/Paladins.java`, a new `K/PaladinSkills.java` (the skill-bar pattern of `GraveSkills`/`ForceSkills`),
`K/OathGifts.java`. Ordinary Paladins have no skill-bar moves yet: this gives them the slot.

| Row | Build on |
|---|---|
| go-spear: a piercing spear of light | `ArtFlights` |
| go-descent: leap into the sky, fall on the foe as a judgment | the Cleric's Pillar of Judgement for the strike |
| go-gates: gates in the sky fire spears without rest | Arsenal's `ArsenalGates` is the Powers twin; this is Kingdoms' own |
| go-floating: three spears behind you, thrown one by one or held as a front shield | Arsenal's `ArsenalWing` formations as the model |
| go-wings: six wings of light: three cutting dashes and a burst of feathers | new |
| go-choir: three guardian angels skewer foes and block hits | new summon (`ArtSpirit` shape); **angels need a lore placement** |
| go-hand: a colossal hand of light falls where you mark (ultimate) | the Cleric's Patron's Hand (`GreatPrayers`) is nearly this; gate it like the patron colossus (`colossus/Colossi`, level-gated, once a day) at a lower level |
| go-passive: healthy you regain power, hurt you hit harder, kills charge a demon form | **Andy: "should be available to divineborn paladins"** = `DivineBorn.is(p) && Paladins.keeping(p)`. No demon form exists anywhere; it needs a lore placement (a demon form for the divine-born) |

---

## Track 13: Monks (8 rows)

Files: `K/Monks.java`, `K/KiArts.java`, `K/WayOfForce.java`, `K/ForceSkills.java`, `K/forms/FistForms.java`.

| Row | Build on |
|---|---|
| zy-needle: charged fists release waves; in the air each hit fires one, or dive | `WayOfForce`'s Force gauge and Stone Fists |
| zy-dash: a charging dash that pummels | Flurry (`KiArts`), Hundred Fists |
| zy-kick: a backflip kick that launches far and dizzies | new; AirCombo's launcher for the throw |
| zy-airwaves: hover and throw three punches that fly and burst | Step of the Wind for the hover |
| zy-terrain: slam the ground, a wave lifts the earth round you | `FistForms` Ground Stomp (a shockwave ring), with lifted blocks (`BlockCluster`) |
| zy-barrage: blows, a launch, follow and slam (ultimate) | Z Fighter's `ZFighterRush` "Skyward Chase" is this already (Powers); Monks get their own on the skill bar |
| zy-passive: bare fists hit harder | `ClassPerks.MONK_FIST_DAMAGE` exists: raise it, or add for Z Fighters too (Q3) |
| zy-weapon: bracelets for a building punch combo, a cone of shockwaves | no bracelet combo or cone exists (`FistForms` has Ground Stomp and Falling Fist); a wrist slot exists (`baubles/Baubles`). Andy's note "monk z fighter no warrior born or verdant or frostborn or rubber": see Q3 |

---

## Track 14: combos (13 rows), last

Two kinds exist in Andy's picks:
- **Two powers, two players:** `combat/TwinStrike` already fires a pair finisher when two allies hit one foe within 60
  ticks (pairs keyed by power id: Cryo+Smoke, Darktide+Arsenal, Gravity+Wind, ...).
- **A power and a class:** a player can hold a Kingdoms class beside a power (`K/Classes`: "A class sits beside a
  power"), so "gravity paladins", "gravity fire sorcerers" and so on can be one player.

Plan: give TwinStrike class ids too (Kingdoms tells Powers through `KingdomsCompat`), and add a one-player path: a power
blow and a class art landing on one foe within 3 s. Q7 asks if both paths are wanted.

| Combo | Pair |
|---|---|
| sp-c-ascension: lifted, then a pillar of light slams them | Gravity + Paladin ("gravity paladins") |
| sp-c-pit: a dark pool, they sink, can't move, +25% taken | Gravity + Darktide |
| sp-c-quake: a crack lifting blocks along its line | Andy: "give to earth sorcerers": an Earth art (`K/EarthArts`), not a combo |
| sp-c-collapse: a small black hole, orbit, then flung out | Gravity's own (no partner) |
| sp-c-plasma: a pulling, shocking field | Gravity + Lightning Sorcerer |
| sp-c-meteor: a burning rock, a lava crater | Gravity + Fire Sorcerer |
| rx-steam: a steam burst | Fire Sorcerer + Cryo |
| rx-deflagration: a fireball in lightning | Fire + Lightning Sorcerer (one player can't be both: two players) |
| rx-blackflame: water can't quench it; it jumps on death | Fire + Death Sorcerer: `ElementSpells`' Black Flame already burns in water and leaps after 5 s; add the leap on death |
| rx-sacredfire: a golden flame cross that never burns friends | Fire Sorcerer + Paladin |
| rx-storm: a blinding cloud with stunning sparks | Lightning Sorcerer + Smoke |
| rx-scalpel: an electric wound; each hit jumps | Lightning Sorcerer + Chrono |
| rx-nightmare: darkness, three red-eyed shadows | Smoke + Death Sorcerer |

`core/wet/Wet` (wet bodies carry lightning) is the pattern for "one element changes how another lands".

---

## Lore

Most of this joins things the canon already has (the Sorcerer elements, Death Sorcerers and the Reaper, pacts, Chrono,
Xenoform). The five new things have `(new)` placements in `Lore.md` (2026-12-06) waiting on Andy: **The fallen face**
(the divine-born demon form, under the Divine-born), **The patrons' hands** (the angels and the spears of light, after the
patrons' colossi), **The Herald** (the Death Sorcerer's Last Card: the oldest of the old dead, not the Reaper's), **The
Chrono's room** (the gold room, after the Tinkerer's drawings) and **The green goblin** (the nature companion, after the
swamp goblins; which caster gets it waits on Q1). Their tracks don't ship until he approves them.

## Order

Two at a time, a Powers track beside a Kingdoms track so they never touch the same files:
1. Gravity (1) + Fire Sorcerers (8)
2. Chrono (5) + Lightning Sorcerers (9)
3. Smoke (2) + Death/Blood Sorcerers (10)
4. Cryo (3) + Paladins (12)
5. Resonance (4) + Monks (13)
6. Arsenal (6) + Xenoform (7)
7. Nature (11), once Q1 is answered
8. Combos (14), last: it needs the others in.

Each track: build (`./gradlew build`, and `kingdoms` for Kingdoms tracks), its lang lines, and a line in the codemap.

## Open questions

- **Q1** The nature fruit: Andy picked Wild Sorcerers, but Wild is chaos magic. Druids (`GreenArts`), the restoration
  element, or a new nature element?
- **Q2** No fall damage closes Gravity's "survive a hard fall" ascension route. Keep it by counting a hard landing
  (a fall that would have done `ASCEND_FALL`) without the hurt, or drop that route?
- **Q3** "monk z fighter no warrior born or verdant or frostborn or rubber" on the fist row: does it mean the fist kit
  goes to Monks and to Z Fighters, except Z Fighters of those four lineages? Or only to a Z Fighter who is also a Monk?
- **Q4** Sorcerers have no ultimate (`SparkCrystalHud.ultimate` is a stub returning false). Fire Serpent, Electric Orb,
  Last Card and the Titan need one: a Sorcerer ultimate unlocked at a level, once a day like the patron colossus?
- **Q5** The music kit's firework rain and bomb whirl: MagicFx bursts instead of fireworks, per the magic-fx rule?
- **Q6** No new items anywhere (lance, lightning staff, living staff, bracelets ride on what exists), as Andy said for
  the staff?
- **Q7** Combos: both kinds (two players with TwinStrike, and one player with a power and a class), or one?
- **Q8** The gold room's size. You said "as large as the time stop area", but the Time Stop has no area: it stops the
  whole server. Options: (a) the dome is 96 blocks round the caster (the stop's boss range), drawn only, the whole server
  still stops; (b) the Time Stop shrinks to the dome (only what's inside stops; a new freeze written on StasisField,
  since vanilla's tick freeze can't take a radius), at a size you pick; (c) the dome is a set size (say 24 blocks) and
  only shows where the caster stands.
