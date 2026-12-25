# The guard and the parry (Powers 0.17.67)

> **Replaced 2026-12-25.** The old fight was taken out (#4118) and the guard rebuilt on the new core: `fight/Guard`,
> `fight/GuardStance`, `client/fight/GuardClient`, `client/fight/GuardView`. A blow is stopped only where it meets the
> guarding weapon, a parry is a blow met in the first 8 ticks of the raise, and the five guards are five places the weapon
> can be. What follows is the history of the old one; none of its classes are left.

Andy (2026-10-27): "https://www.curseforge.com/minecraft/mc-mods/mallard-guard can we incorporate this? I want parries
to be more possible than the system we have, and make combat more dynamic now that we have lockons. Its getting closer
to epic fight mod."

## Why our own
| Mod | Loader / newest | Licence | Can it ship unchanged? |
|---|---|---|---|
| Mallard Guard (zeli-024) | NeoForge 1.21.1 only; Fabric "planned, not started" | All Rights Reserved | No: no Fabric, no 26.3, and ARR |

Ideas only; no code, art or names taken. What it does, from its CurseForge page: one guard button (right click) whose
stance moves from Perfect Parry to Parry to a plain Guarding Block the longer it's held, for weapons, tools and shields,
each window configurable; it pairs with Better Combat.

## Before this patch
- Everyone: vanilla shields only (full block after a 0.25 s raise, no parry).
- Z Fighter (bare hands): parry in the first 6 ticks of the guard. Darktide (bare hands, katana, knife): first 5 ticks.
- Kingdoms Combat Arts chain, finishers on the downed, the dodge and feathers, the lock-on (middle mouse), Z Fighter poise/K.O.

## What we built
- `combat/Guard` (server). Every melee weapon or tool with nothing on right click gets vanilla's `blocks_attacks`
  component (Fabric `DefaultItemComponentEvents`): right click raises it like a shield (third-person arm pose, axes
  knock it aside), it stops 60% of a frontal blow, and each blocked blow costs feathers (0.6 per damage, half-feathers);
  with none left the guard breaks (2 s, a short stagger). It stands aside when the off hand holds a non-weapon (a torch,
  food, a shield or bow still work) and for Darktide's own guard.
- Parry windows, counted from the raise, for that weapon guard and for shields alike:
  - 0-5 ticks: **perfect parry**. Nothing taken (arrows too), the attacker shoved and stunned 1.5 s, a player attacker's
    weapon on a 1 s cooldown, 2 feathers back, and your next blow on them within 2 s does 1.5x.
  - 6-12 ticks: **parry** (melee). Nothing taken, a smaller shove, 0.6 s stun, next blow within 1.25 s does 1.25x.
  - Locked onto the attacker: +2 / +4 ticks on those windows.
  - Since Andy's KingdomCome: Combat - Continue picks (2026-12-18): perfect 0-8 ticks, parry to 18 (rank adds up to 2
    more), a shield 8 more, no lock-on bonus; a tap of F holds the guard up through them; the guard must face the blow's
    side or it only blocks (`Guard.facesBlow`, `Sides`); a block costs the blow's weight x (1 - the guard's
    `blockQuality`) x 1.2, and run dry 55% of the blow comes through the broken guard.
  - People hold sides too (pick n1): `GuardStances.npcLine`/`aim` call `Sides.npcLine`/`npcBlow`, so a person's guard
    shows a side and each blow it throws comes from one and flips it; your parry must face it like a player's. Kingdoms
    reads `Sides.match`/`sideAgainst` for its parry odds (`NpcSides`) and moves sides with `Sides.npcCover`.
  - Mashing: a raise within 15 ticks of the last one, which parried nothing, gets no window. A parry clears it.
- `client/combat/GuardClient`: a small timing bar under the crosshair while the guard is up (white, gold, grey, with a
  red notch moving along), a flash when a parry lands; the lock-on lunge: locked on, with a weapon, a swing at a foe up to
  3 blocks past your reach steps you in.
- `client/mixin/GuardFirstPersonMixin`: the blade turned across in first person while guarding.
- Darktide and Z Fighter parry windows widened to 8 ticks.

## Enemies guard and parry too; attack tells (Kingdoms 0.7.267)
Andy: "Build those ideas too".
- Fighters with a weapon and no shield raise their blade between swings (Kingdoms `MobShields`), shield-bearers their
  shield as before. A blow in the first 8 ticks of that guard is parried; caught with the guard down they still parry
  12% of blows (30% for veterans). A parry restarts your attack timer, slows and pushes you back, and they swing back at
  once. Axes, two-handed weapons and Combat Arts area blows can't be parried by them.
- Every fighter's swing (Better Combat moves) starts with a glint at the weapon: white means you can parry it, red means
  a heavy blow (two-handed or 1.4x+) that Guard won't parry, only block or dodge (`Guard.UNPARRYABLE_TAG`).
- Andy (2026-11-24): "armed enemies should [not] attack with unblockables EVERY attack anymore, it should be closer to
  20%. and the windup should be longer so players can react". A two-handed weapon's swing is red only 1 time in 5
  (`MobCombat.RED_CHANCE`; a one-handed weapon's heavy move already came only now and then and stays red), and a red
  swing winds up about 1.6x longer, 18-30 ticks (`MobCombat.redLength`), its star held as long. A band reading a
  parrier (`FoeLore`) no longer makes every blow unparryable: any of its blows comes red 35% of the time, glinting red.

## Every mob's blow glints first (Powers `combat/AttackTells`)
Andy: "Can you make every mob use this glint mechanic?"
- Every melee mob that attacks through vanilla's MeleeAttackGoal (zombies, spiders, endermen, iron golems, wolves,
  ravagers, our own monsters) or the MeleeAttack brain behaviour (piglins, hoglins, zoglins) now winds up: the glint
  shows at its weapon (or head), and the blow lands 6 ticks later only if you're still in reach and in sight. Its attack
  cooldown is unchanged. Red for heavy hitters (10+ attack damage or a body 1.35+ wide: iron golems, ravagers, wardens),
  whose blows carry the unparryable tag. A heavy hitter by damage alone is red 1 blow in 5 (`AttackTells.RED_CHANCE`);
  a wide body still always is. A red blow winds up 20 ticks (`AttackTells.HEAVY_WINDUP`), a white one 10.
- Custom attacks given the glint by hand: the Burrukai's charge, the Bladeshroom Hunter's cut, ship crews' blades
  (Kingdoms `Crewmen`, now with the same 6-tick wind-up). Kingdoms' Better Combat fighters keep their own wind-up glint.
- Left out: contact damage (slimes, magma cubes, the Wraith flying into you), bows, and powers' own summons.

## Guns glint red; every sailor has a flintlock
Andy: "All guns should red glint too, all sailors should have at least one flintlock as a side weapon, some carry more".
- A red glint and a flint's click at the muzzle 10 ticks before a mob fires a gun: pirates' pistols, guards' muskets
  (Kingdoms `MobCombat.aimed`), and Powers' future gunners before each burst (`FutureGuns.AIM_TICKS`).
- Gun balls and bullets are never parried (tagged unparryable; any TaCZ bullet counts too), and now go through a raised
  guard or shield whole (see "Gunshots go through guards" below). Hitscan shots now count as projectiles, not melee, so they don't cost guard feathers or get parried.
- Every ship's crewman who fights takes up a flintlock with their weapons (off hand if free, else main hand): one,
  two for a quarter of them (gunners always two or more), three for a tenth. They fire one after another, each after
  its glint, then reload them all (Kingdoms `Crewmen.sidearm`, `brace`, `pistols`).

## To check in game
1. Sword, empty off hand: right click raises it; a zombie's blow right after raising is a perfect parry (ring, sparks,
   zombie thrown back and frozen), later ones are blocked for feathers.
2. Sword + torch in the off hand: right click places the torch. Sword + shield: the shield blocks.
3. Two swords (Better Combat dual wield): right click still swings the off hand.
4. Locked on, a swing at a foe 4-6 blocks away steps you in.
5. Darktide katana guard and Z Fighter bare-hand guard work as before.
6. A sword-armed guard raises its blade now and then; hitting it right after it does gets parried (sparks, you're pushed back, it swings back).
7. A white glint before a fighter's swing; a red one on about 1 in 5 two-handed swings, coming noticeably slower, and those can't be parried.
8. A plain zombie glints before each blow and misses if you step back in time; an iron golem's glint is red.
9. A pirate or musketeer glints red with a click before each shot; the ball goes through a raised sword or shield whole.
10. Every ship's crew who fight draw a flintlock; some fire two or three in a row before reloading.

## One timing bar for everything that blocks (Powers 0.18.24)
Andy (2026-10-30): "make the parry meter consistent across all weapons/ powers that block, including z fighters and
darktide", then, on their own windows: "yeah keep that but give a bar that represents their timings".

- Weapons and shields keep `Guard` as before (perfect 0-5 / parry 6-12 ticks, lock-on bonus, mashing rule, red blows and
  shots unparryable). Their bar now also turns grey-only when the raise is too eager to parry.
- Z Fighter's crossed arms and Darktide's guard keep their own parry: one 8-tick window from the raise, a 20-tick
  cooldown after a parry, red heavy blows parried too, and their own outcomes (ki/poise; Flow, empowered R, katana
  riposte, reflect).
- The same bar under the crosshair now draws for them, from their own timings: their window in gold, grey while the
  parry is still cooling down, the red notch moving along it. They call `Guard.showPower(player, start, window, readyAt)`
  when the guard goes up and after a parry, and `Guard.hidePower` when it comes down; the server syncs it to the owner as
  `Guard.SHOWN`.
- Every parry flashes the bar the same way (`Guard.cue`), Darktide's Gedan stance included.
- `Guard.PARRIED` (Fabric event: player, attacker, perfect) fires for every parry of any kind, for drills and quests.
- Not changed: Chrono's Time Flow counters (a held blow answered by right click, not a guard), mobs' own parries
  (Kingdoms `MobParry`), Wind/Gravity projectile deflects, mana spirits' parries.

## Knives parry, daggers throw (Powers 0.18.64)
Andy (2026-10-30): "daggers and knives should be further differentiated, knife is for parrying and dagger will still
throw. just swap their damage and name." Before, Balkon's WeaponMod knife and our Armory dagger both threw on right
click; only the Stone Age primitive and bone knives parried. Andy picked: the WeaponMod knife parries (`armory/KnifeGuard`).
- Right click with a WeaponMod knife (`weaponmod:knife.<tier>`) raises this weapon guard, drawn as a block; letting go
  throws nothing. **Sneak + right click** still throws it, WeaponMod's own way (as it already did for Darktide users).
- The knife and the Armory dagger of each tier (wood, stone, iron, gold, diamond, netherite) swap their held damage,
  read from their registered attack modifiers at start. Thrown damage and attack speed are unchanged. Copper knives
  have no Armory dagger and keep theirs.
- Armory daggers keep their throw, and names are unchanged.

## Shield bang (Powers 0.20.3)
Andy (2026-11-04): "while holding a shield and wielding a weapon, left click slams the shield generating noise and
attracting mobs (or repelling sensitive ones...)".
- Only while the shield is raised (F held) in the off hand with a weapon in the main hand: vanilla ignores
  attack clicks while blocking, so nothing is taken from normal attacks. `HeldInput.locksAttack` keeps Better Combat
  from swinging on the same click.
- The client sends `ShieldBang.Click`; with nobody to bash in reach it's the bang, and the server checks the hands again (`ShieldBang.ready`) and a 10-tick cooldown.
- Hostiles (`Enemy`, not `NeutralMob`) with no target within `DRAW_RANGE` (24) walk to where you stood; skittish mobs
  (wild `Animal`, `AmbientCreature`, water creatures; not neutral, tamed, ridden or leashed) within `STARTLE_RANGE` (16)
  run `FLEE_DISTANCE` away. Goal mobs get a navigation path, brain mobs a walk target.
- With anyone in front within `BASH_REACH` the click is a shield bash (`BASH_FEATHERS` 2, bare-handed too): you step in,
  and they take damage, a shove, Darktide's stun, and a raised shield is disabled.
- Held past `THROW_MIN` (6 ticks) the click charges the shield throw instead (bar to `THROW_FULL`, 30 ticks), thrown as
  it's let go (`ShieldMoves.hurl`): harm, range and hops grow with the charge. It is the Shield Throw perk's.
- The bang, the bash and a thrown shield landing throw sparks and splinters by material (`ClashFx.clang`).
- A parry's shove, stun, shakes, hold, flinch and sound go by the guard's material (`ParryImpact`: metal, wood, bare).
- In Combo Clash's combat mode F still raises whatever blocks (`GuardKey.guards`); its own block is only for hands with
  nothing that blocks, and a weapon there sparks through `ComboClashCompat.feel`.
- Metal on metal (`ShieldBang.metal`: metal words in the item id, or the `jaymospowers:clanging_metal` tag) also calls
  `WebSymbiote.noise` (hosts within 12 flinch) and startles `WebSymbioteBlob`s within 12. Tinkers-built weapons whose
  ids carry no metal name don't count unless added to the tag.

## The body's side (ArmedPose, ParryPose)
- `combat/Armed.kind` says how a held weapon is carried (one hand, two hands, polearm); `client/combat/ArmedPose` draws
  the stance, the draw and the low guard from it on every player.
- `ClashFx.met` (every block, parry and fighter's parry) calls `Armed.met`, which sets `Armed.MET` (synced to all): the
  time, the line (high, low, hanging, from the height the blow came from) and whether it was a parry.
  `client/combat/ParryPose` holds a raised weapon guard across the body, moves it to that line for `HOLD_TICKS`, and
  rocks the body back for `RECOIL_TICKS`. It runs on any humanoid model, so mobs show it too.

- A perfect parry made with a blade bats an arrow back at its shooter at half speed (`combat/Swat`); balls and
  unparryable shots are only ever blocked. Darktide's guard is seen swinging at every shot it meets.
- A Wheel Cut (Kingdoms' `forms/SpecialCuts`) tags its striker unparryable for the blow, as a heavy tell does.

## Red blows parried with tight timing
Andy (2026-12-12): "can you make red attacks parryable with percise timing?"
- A red blow (its attacker carries `Guard.UNPARRYABLE_TAG` as it lands: a mob's red tell, Kingdoms' heavy swings and
  bosses, a player's held heavy) now meets a parry when the weapon guard or shield went up no more than
  `Guard.RED_PARRY_TICKS` before it lands: 2 ticks untrained, 2 / 3 / 4 with Keen Timing ranks 1 to 3. There's no
  lock-on bonus, and no plain-parry band after it. Caught there it's a perfect parry, with a perfect parry's ring,
  sparks, shove, stun and riposte. Any later, or on a too-eager raise, the guard only blocks it, as before.
- Still never parried: gun balls and bullets, a red shooter's hitscan shots, the auto parry after a parry, and Kingdoms'
  spark. Chambering still skips red blows. Mobs' own parries of your blows are unchanged.
- The same in Kitchen's copy (`com.jaymoskitchen.pw.combat.Guard`), for Vanilla+.

## Gunshots go through guards
Andy (2026-12-12): "gunshots should be unblockable".
- A gunshot (a tagged ball, any TaCZ bullet, or a red gunman's hitscan shot: `Guard.shot(DamageSource)`) now passes a
  raised weapon guard or shield whole, on players and on mobs alike, and costs no feathers or wind to hold. Unlike a
  yellow blow it doesn't knock the guard aside: the guard stays up for the next blow. Still never parried.
- The powers' own guards (Darktide's, a Z Fighter's) are unchanged. The same in Kitchen's copy, for Vanilla+.

## Guard sets: which guards each weapon holds
Andy (2026-12-21): "all weapons should have a high middle low guard, with light weapons and swords getting hanging and
long guard, as well as the shield only having a middle guard by default, and players can input their own stances from
what we have now".
- `combat/GuardSets` sorts what F raises into three groups: shield (middle), blade (all five) and weapon (high, middle,
  low). Each player can change a group's set (the Guards page: `StringsStylesScreen`, Kitchen's `StringsScreen`); it is
  saved, synced to everyone and kept through death. `GuardStances.set`, `form` and `stepped` all keep to it, and a raise
  starts on `GuardStances.home`.
- Every guard, the long one included, stops all of a blow from the front; the guard only moves the parry window.
- Poses: long is couched like the spear (hilt at the hip, point at the face), low is kendo's gedan (hands low, point at
  the knees). Third person: `tools/gen_weapon_stances.py` (GUARD_LINES, GUARD_FORMS), with `ParryPose` where no clip
  plays. First person: `client/combat/GuardHold`, one hand place and one blade line for each guard.
- The game turns a blocking weapon itself in first person (`submitArmWithItem`, any blocking item but a `ShieldItem`).
  `GuardHold` takes that turn out before laying the weapon; anything else posing a raised weapon there must too.
- People (Kingdoms `NpcGuardLines`) with a raised shield stay on the middle line.
