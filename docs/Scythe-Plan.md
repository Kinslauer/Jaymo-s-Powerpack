# The scythe's reason to be carried: the plan (2026-12-06)

A draft (the `draft-addition` skill). **Andy's picks (2026-12-09, Scythe Picks page):** rework the scythes we have; Mowing plus
the draw cut; 0.85x on one foe; Swathe I-III; **a scythe forms family of its own** (not the spear family: step 4 is dropped,
step 6 is taken); all scythes mow; the levy carries them; the rest of the video later; lore approved. Steps 1-3 are built
(`combat/Mowing`); the levy and the forms family wait on their own questions.

## 1. The ask

Andy, after a video on Minecraft's combat (youtube.com/watch?v=WaAaS6nL8iY): "every weapon needs a reason to use it and
we should add a scythe."

The video's scythe is "designed around a powerful sweeping attack, dealing a substantial amount of damage, simultaneously
knocking back any enemies caught within a 100° arc", with "a relatively long attack cooldown", "incredibly effective at
creating some breathing room when you're outnumbered", plus an enchantment it calls *reach* that widens the arc in three
levels "eventually reaching a massive 240° arc". Its point: the sword is "good at everything, great at none", and each
other weapon should be the best at one thing.

- **Who it's for**: any fighter who gets surrounded: the Warlord (two-handed weapons are theirs, `ClassPerks` WARLORD),
  anyone holding a gate against the risen dead or a raid, and PvP when one player is jumped by three.
- **Where in the game**: from the start. The war scythe already comes in wood, stone, iron, gold, diamond and netherite.
- **Ideas only** from the video (it is a video of suggestions, no code or art).
- **The three rules for living things**: no animal, plant or people's way of life is added, so they don't apply.

### The scythe is already in the pack

We don't need a new item. There are four scythes already:

| Scythe | Where | What it does today |
|---|---|---|
| **War scythe**, 6 tiers | `armory/Armory.java:127` (5.0 damage, -3.0 speed) | Better Combat `combo_war_scythe`: two 150° flat cuts and a 360° whirl at 1.3x |
| **Scythe** (tinkered farm tool) | `tinkering/ToolType.java:36` | Harvest, Shearing, a 3x3 mowing box; fights with the same `combo_war_scythe` swings |
| **Hornscythe** (the demon-sworn Bane's) | `armory/BaneWeapons.java:35` (6.5, -2.8) | same swings |
| **Soul Scythe** (the Reaper's keeper forges it) | Kingdoms `SoulArts.java:95-99` (a netherite war scythe with a tag) | half of each blow carried to others within 3 blocks (`SCYTHE_REAP`) |

So Andy's ask, read against the code, is really: **the scythe exists, but it has no reason to be carried.** The next
section shows why.

### Why nobody would pick the war scythe today

The other big two-handers, from `data/jaymospowers/weapon_attributes/combo_*.json` and `Armory.WEAPONS`:

| Weapon | Damage, speed | Its swings (arc, damage) | Something only it does |
|---|---|---|---|
| Claymore | **5.5**, -3.0 | 180° 0.8, 180° 1.0, overhead slam 1.4 | (none found) |
| War axe | 7.0, -3.2 | 180° 1.0, slam 1.4, 360° spin 1.1 | knocks a raised shield aside |
| Glaive | 4.5, -3.0 | 150° 0.8, 150° 0.8, 360° whirl 1.3, 180° 1.2 | hooks a rider off their mount; in the spear Weapon Forms family |
| **War scythe** | 5.0, -3.0 | 150° 1.0, 150° 1.0, 360° whirl 1.3 | hooks round a raised shield; drags a wall-climber down |
| Sword | (tier) | 120°, 120°, stab, 360° whirl 1.1 | (the all-rounder) |

- The **claymore** does more damage than the war scythe at the same speed and sweeps wider (180° against 150°).
- The **glaive** has the same 360° whirl, and Weapon Forms moves besides.
- Every Better Combat swing already hits **everyone** in its arc (`compat/mixin/VillagerSweepMixin`: "whose arc strikes
  everyone in it"). Every two-hander's arc is widened 1.25x (`core/TwoHanded.java:18`), and the Warlord's Cleave carries a
  two-handed blow on to more foes (`ClassPerks.java:800`). **Hitting a crowd is something every big weapon does already.**
- The scythe is in **no Weapon Forms family**: it isn't in any `form_*` tag, so it has no learned moves at all. The
  glaive, halberd and quarterstaff joined the spear family (Decisions, 2026-11-12).

What the scythe does have is good, and it stays: it reaches round shields, drags climbers down, trips a foe on a shove
(Kingdoms `Shoves`, the `hooked` tag), and severs limbs as a blade.

## 2. Where it lives in the lore

What the canon has now:
- **The levy and its coat** (approved 2026-11-18): "A realm at war musters a levy from its villages, and each man is given
  a coat with the realm's badge."
- **Fields and mills**: "Fields are ploughed and manured ... Grain goes to hand quern, horse mill, windmill or waterwheel."
- **The dead walk together** (approved 2026-11-17): the old dead "walk in crowds, the way they once went out to the
  fields, and a few carry the hoe or shovel they were buried with."
- **The Reaper** (Andy, 2026-11-14): "Where a ghost lingers, it steps out to take it with the scythe."

The war scythe is what a real levy carried: a farm scythe with its blade reset to stand straight up the shaft. That gives
it a people (the villages' levy), a maker (the village smith, not the armourer) and a reason (the scythe was made to walk
into a field of standing grain and take as much of it as it can). That is the crowd-fighting reason, in the lore's own
words.

**(new) The levy's scythe** (Claude's placement for Andy's scythe ask, 2026-12-06, for Andy to approve). A village that
sends men to the levy can rarely send them armed. Its smith takes the scythes down off the barn walls and resets each
blade to stand straight up the shaft, and that is the war scythe. It was never made for one man. A mower walks into
standing grain and takes as much of it as the swing will hold, and a scythe in a fight does the same: alone against one
trained sword it is slow and clumsy, but the more there are in front of it, the more it takes. So the levy stands its
farmers in a line against a charge, and the realms' knights, who laugh at one scythe, do not laugh at a field of them.
It is why the Reaper carries one too.

## 3. The roadmap, by what players notice most

Each step stands alone. Sizes: S under a day, M one PR, L more than one. Numbers are where to start, to tune by playing.

| # | Step | Where | Proof |
|---|---|---|---|
| **1** | **Mowing: the more it catches, the harder it cuts.** A scythe swing that catches 2 or more foes deals +20% to each of them for every foe past the first, up to +60% (4 foes). A swing that catches only one foe deals 0.85x. Every weapon Better Combat files as `scythe` gets it (the six war scythes, the farm scythe, the Hornscythe, the Soul Scythe). A tooltip line on each: *"Mows: the more it catches, the harder it cuts. Clumsy against one."* (M) | New `combat/Mowing.java` (Powers). A new `compat/mixin/MowingCountMixin` on `ServerNetwork.handleAttackRequest` reads `C2S_AttackRequest.entityIds().length` before the blows land, and sets the swing's count. Damage is scaled per hit while that swing's blows land (not through an attribute: the Warlord's bonus is an attribute modifier, `ClassPerks.java:413`, so it can't vary per swing). Tooltip from the client item-tooltip callback. | Build. In game: iron war scythe against 1 zombie, then against 3 in a row; read each one's health with `/data get entity @e[type=zombie,limit=1,sort=nearest] Health` before and after, and compare with an iron claymore on the same targets |
| **2** | **The draw cut: foes go sideways, the whirl clears space.** A scythe cuts by drawing through, not chopping, so its two flat cuts shove each foe caught 0.5 block sideways the way the blade travels (+0.2 away). That bunches a crowd up for the next swing (more in front of it, more Mowing). The third swing (the 360° whirl) throws everyone it catches 0.9 block straight out from you: the video's "breathing room". (S) | `Mowing`; the direction comes from the swing's animation, which the server already records per swing (`core/wounds/SwingCuts.note`, called from `compat/mixin/IncomingSwingMixin`). Push as `power/web/WebMorph` does its scythe (`WebMorph.java:563`): sideways, in our own style. `PetSafe.spared` is respected. | 3 zombies in a line: the first two cuts pile them to one side; the whirl scatters them |
| **3** | **Swathe enchantment, I to III** (the video's *reach*, renamed: in this pack "reach" already means how far a weapon reaches, `TwoHanded.REACH` and `BetterCombatWeapons.reach`). A swathe is the width a mower's single swing cuts. Each level adds 20° to the scythe's flat cuts: 207°, 227°, 247° (today 187.5°). The whirl is already 360°. Rare (weight 2), scythes only. (S) | `data/jaymospowers/enchantment/swathe.json` (no effect of its own, like the shape of `crushing.json`); new tag `tags/item/enchantable/scythe.json`; lang. Better Combat finds targets on the client, so the arc is widened in `client/compat/mixin/TwoHandedSweepMixin.widerArc` (line 31): read the main hand's Swathe level and add after `TwoHanded.arc`. | Enchant III: hit a zombie standing at your side (about 110° off) |
| **4** | **The scythe learns forms: the spear family**, as the glaive did (Decisions, 2026-11-12). Add the war scythes, the Hornscythe and the farm scythe to Kingdoms' `form_staves` tag. Mill Charge and the spear family's arts then work with a scythe. (S, data only) | `kingdoms/src/main/resources/data/jaymoskingdoms/tags/item/form_staves.json` | `/forms` with an iron war scythe in hand lists the spear forms |
| **5** | **The levy carries them.** Poor realms' levy guards are sometimes given a war scythe instead of a spear (about 1 in 4), and their blows mow too. Ties to the (new) lore line. (M) | Kingdoms `GuardKit.weapon` (where a guard's weapon is chosen); Mowing for mobs in Kingdoms' fighting AI where a mob's sweep is dealt (`Blows`), since mobs don't send Better Combat's attack packet. | A poor village's guards: some hold war scythes; one surrounded by 3 zombies mows them |
| 6 | **A scythe's own family of forms** (later, if Andy wants more than step 4): two or three reaping moves of its own, such as a low cut at the legs that trips everyone in the arc (`Tripped` already does the falling). (L) | Kingdoms `forms/`, a new `ScytheForms` beside `SpearForms` | (its own plan) |

**Simplest first step: 1 (Mowing, with its tooltip line).** It's playable alone, it is the reason to carry a scythe, and
it shows whether the numbers feel right before anything else depends on them.

## 4. The sceptic

- **"Add a scythe" would make a fourth one.** There are six war scythe tiers, a farm scythe, the Hornscythe and the Soul
  Scythe. Another item would split them. This plan reworks what's there (question 1).
- **Copying the video's numbers would make our scythe worse.** Its 100° arc is narrower than ours (150° x 1.25 = 187.5°),
  and its top level, 240°, is only a little past what we already have. Steps 3's angles start from ours.
- **"Wide sweep with knockback" isn't a reason here.** Every two-hander already hits everyone in a wide arc, and four of
  them whirl 360°. A wider arc alone wouldn't set the scythe apart. Hence Mowing: the scythe is the one weapon that gets
  **better the more foes it catches** and worse against one.
- **Crowds take turns** (`combat/Crowds.java:43`, `ACTIVE = 3`): only 3 melee mobs come at a player at once, and the
  rest circle 4.5 to 6 blocks out (`RING_IN`, `RING`). Against mobs a scythe usually catches about 3, so +40% is the usual
  bonus and +60% is for PvP or the whirl reaching into the ring. That cap of 4 is on purpose.
- **Balance, stacking.** Mowing on top of the Warlord's Cleave (`ClassPerks.java:800`, which carries the blow on to more
  foes) and the Soul Scythe's reap (`SoulArts.SCYTHE_REAP`, half a blow to others) could get big. Proposal: Mowing counts
  only the foes in the swing's own arc, and the extra hits from Cleave and Reap don't count and don't get the bonus.
- **The 0.85x against one foe is a real nerf** for anyone who uses a scythe now for duels. That's the "good at one thing"
  the video asks for, but it is Andy's call (question 3).
- **Players only, at first.** Mowing reads Better Combat's attack packet, which only players send. The Harvest Lich,
  the Reaper's executions, Banes with the Hornscythe and NPC guards don't send it, so they don't mow until step 5.
- **The farm scythe fights with the war scythe's swings** (`weapon_attributes/tinker_scythe.json` points at
  `combo_war_scythe`), so it would mow too. Real, and sympathetic (it is the same blade), but a farmer's tool becoming a
  good crowd weapon may not be what Andy wants (question 6).
- **A clash to put in front of Andy**: today (Decisions, 2026-12-06, SPMovesets other fruits) Andy did **not** pick the
  SPMovesets "scythe". That was a fruit moveset's summoned weapon, not the armory's war scythe, so I read it as no
  ruling on this. Flagged in case it meant "no scythe moves".
- **A name clash avoided**: "Reaping" is already lore (the Death Sorcerer's soul jars, `SoulJars`, Lore "Reaping") and
  the Soul Scythe "reaps". So the passive is **Mowing** and the enchantment **Swathe**.
- **Nobody will find it without the tooltip.** The reason has to be on the item. The line in step 1 is part of the step.
- **Lag**: none worth naming. One count per swing, one push per foe hit.
- **Griefing**: the sideways shove can push players off ledges in PvP. That's what a mace's knockback does already, and
  the push is small (0.5 block).
- **Missed chance**: `Tripped` (bolas falls) is there for a later leg-cut form (step 6). The video's other ideas (the
  dagger with *pressure*, the thorn hook, fletching-table arrows, mob magic) are outside this ask; question 8.

## 5. Keep what works

Stays as it is:
- The swings: `weapon_attributes/combo_war_scythe.json` (150°, 150°, the 360° whirl), and the 1.25x two-handed arc,
  1.35x box and 1.25x reach (`core/TwoHanded.java:14-18`, `client/compat/mixin/TwoHandedSweepMixin.java`).
- The hook round a shield (`combat/Shields.java:104` `hooks`, `:114` `hookedBlock`, `mixin/ShieldHookMixin`); the drag
  off a wall (`armory/ArmoryHits.java:70`); the trip on a shove (Kingdoms `Shoves.java:41`, tag `hooked`).
- The farm scythe's Harvest, Shearing and mowing box (`tinkering/ToolActions`, `ToolAreas`).
- Its kind for finishers, wounds and cuts: `combat/WeaponKind.java:229` (POLEARM), `combat/RegionSwings.java:103`,
  `core/finisher/Finishers.java:433`, `core/Dismember.java:208`.
- The Soul Scythe and the Hornscythe as they are (`SoulArts`, `BaneWeapons`, Kingdoms `BaneArms`).
- Damage and speed in `Armory.WEAPONS` (5.0, -3.0): Mowing is the change, not the base numbers.

What holds it back: it does nothing the claymore and glaive don't do as well or better, and it has no forms.

Changes in order of impact: Mowing (step 1, new `combat/Mowing` plus a mixin beside `IncomingSwingMixin` in
`jaymospowers.bettercombat.mixins.json`), the draw cut (step 2, same class), Swathe (step 3, one line in
`TwoHandedSweepMixin.widerArc` plus data), the forms tag (step 4), the levy (step 5, `GuardKit.weapon`, `Blows`). New
code goes beside the old, in the old style: tuning constants at the top with a line each, `Andy:` quotes in the class
comment.

## 6. Choices

**What makes it the crowd weapon.** For: fun, a clear reason on the tooltip, fit with the lore, cost, what it does to the
other weapons.
- (a) A wider arc only (the video): cheap, but the claymore and glaive are already close, so the reason stays thin.
- (b) **Mowing** (damage grows with foes caught, weaker against one): a reason no other weapon has; one mixin and one class.
- (c) Knockback only: gives breathing room, but every heavy weapon already knocks back.
- *Recommended: (b) with the draw cut of step 2 (which is (c) done the scythe's way).* If Andy wants the scythe to stay a
  good duelling weapon too, drop the 0.85x and keep only the bonus.

**How the count reaches the damage.**
- (a) **Read Better Combat's attack packet on the server** (`ServerNetwork.handleAttackRequest`, which has every caught
  foe's id before any blow lands): exact, and we already inject into `ServerNetwork` (`IncomingSwingMixin`).
- (b) Count hits per attacker per tick and top the damage up at the end of the tick: needs no mixin, but a second hurt in
  the same tick runs into invulnerability frames.
- *Recommended: (a).* What would change it: a Better Combat update that changes the packet; then (b).

**The enchantment's name and size.** "Reach" (the video) clashes with what reach means here. *Recommended: Swathe I to
III, +20° a level (207°, 227°, 247°), close to the video's 240° top.* Bigger steps would make III nearly a full circle,
which is the whirl's job.

**Forms.** Join the spear family (data only, the glaive's way) or a family of its own (an L patch). *Recommended: join
now, own family later if Andy wants it.*

## 7. Questions for Andy

1. Rework the war scythe we have (all four scythes), or a new scythe item? *Recommended: rework.*
2. The crowd reason: Mowing plus the draw cut, the video's wider arc only, or knockback only? *Recommended: Mowing plus the draw cut.*
3. Is the scythe clumsy against one foe (0.85x)? *Recommended: yes; that's its weakness.*
4. The enchantment: Swathe I-III up to 247°, the video's name "Reach", or none? *Recommended: Swathe.*
5. Forms: join the spear family now, its own family, or none? *Recommended: spear family now.*
6. Does the farm scythe (and the Hornscythe and the Soul Scythe) mow too, or only the war scythes? *Recommended: all of them.*
7. Should poor realms' levy carry war scythes, and mow (step 5)? *Recommended: yes.*
8. The rest of the video (the dagger with Pressure, the thorn hook, fletching-table arrows, mob magic): leave it, or a
   pick list of them, with a check of every weapon's niche ("every weapon needs a reason")? *Recommended: a pick list
   and the niche check, after this.*
9. Approve the lore paragraph **The levy's scythe** (section 2)?

## 8. Checked

- **Confirmed** (read): `Armory.java:127` (war scythe 5.0, -3.0) and `WEAPONS`; `combo_war_scythe.json` and the
  claymore, glaive, war axe, sword, longsword, spear and quarterstaff combos (arcs and multipliers in the table); every
  war scythe tier, `hornscythe.json` and `tinker_scythe.json` point at `combo_war_scythe`; `TwoHanded.java` (1.25 reach,
  1.35 box, 1.25 arc); `TwoHandedSweepMixin` (client, `findAttackTargetResult`, arc in `RadialFilter`); `ArmoryHits`
  (hook drag at :70); `Shields.hooks` (:104); `WeaponKind.ofCategory` (scythe -> POLEARM); Kingdoms `Forms.Family` and
  every `form_*` tag (no scythe in any); `hooked.json` (has the war scythes); `ClassPerks` Warlord Cleave (:800) and
  `Discipline.sweep`; `SoulArts` scythe constants (:95-99, :166); `Crowds.ACTIVE = 3`, `RING_IN 4.5`, `RING 6.0`;
  `crushing.json` (the enchantment shape); `IncomingSwingMixin` (injects `ServerNetwork.handleAttackAnimation`,
  calls `SwingCuts.note`); the Better Combat jar in the Prism instance, `bettercombat-fabric-3.2.2+26.3.jar`:
  `Packets$C2S_AttackRequest` holds `comboCount` and `int[] entityIds`, `ServerNetwork.handleAttackRequest` exists
  (javap). Lore.md paragraphs quoted in section 2; Decisions 2026-11-12 (staves join the spear family) and 2026-12-06
  (SPMovesets scythe not picked).
- **Assumed or inferred**: that Better Combat's server doesn't re-check the arc's angle (only distance), so widening the
  arc on the client is enough for Swathe. `TwoHandedSweepMixin` already works that way, which suggests it, but I didn't
  read `handleAttackRequest`'s body. That `GuardKit.weapon` and `Blows` are the right places for step 5 (from the
  codemap lines, not read). That `comboCount` tells the whirl (third swing) apart; the animation name via `SwingCuts`
  is the fallback. Which per-hit damage hook Mowing should use: not chosen yet (the Warlord's bonus is an attribute
  modifier, `ClassPerks.java:413`, so it isn't that).
- **Not checked**: no game run, so none of the numbers are played. The video's other weapons beyond what it says.
  Vanilla Sweeping Edge on Better Combat weapons.

## Second round (Andy's Scythe Forms Questions, 2026-12-09)
- Forms: 3 arts and a masterstroke: Leg Reap, Mower's Walk, Neck Hook (not Windrow); masterstroke The Last Sheaf (a circle through every fallen foe near you).
- Taught by the levy's sergeants (veteran guards) in poor realms and villages.
- Levy: militia only, in realms that aren't iron-rich plus village guards; iron war scythe, stone floor, priced as a spear.
- NPCs mow: same bonus, same push.
- Swathe: keep the 2% pillager/vindicator scroll.
