# Octo Reactor implant: plan (draft, nothing built)

Andy, 2026-12-06: "I'd like to draft a new item and ability for Tinkerer, like the rig core that the octaworms come out
of. When you hide the chest piece, that single core should be craftable and implanted through the chest by absorbing a
new rig."

What he's pointing at already exists as a look: hide a worn Octo Core with the inventory's eye button and the suit's
plates go, the reactor stays lit on the chest, and the four arms come out of it
(`src/client/java/com/jaymospowers/client/rig/RigOctoClient.java:447` `onReactor`, mounts `MOUNT_FRONT` at `:202`;
`RigSuit.java:459` draws the reactor alone). He wants that reactor to be a thing of its own: made, then put *into* the
Tinkerer's chest, so it's part of the body rather than a worn piece.

Working names (Andy to rename): the item is the **Octo Reactor**; the Tinkerer's ability is **Implant** (a Tinkerer tree
perk); a reactor in someone's chest is "implanted".

## 1. Examine, place it, then plan

**The problem.** A Tinkerer crafts the single reactor and has it go in through their chest ("absorbing a new rig"),
after which they *are* the Core: the reactor shows on the chest, the arms come out of it, and the chest slot (and the
back slot) stay free for real armour or anything else.

**Who it's for.** Tinkerers (Kingdoms' sworn calling, `Classes.PlayerClass.TINKERER`), mid-game: after they can reach
Rig salvage and a Rig Forge. Everyone else keeps today's Octo Core, worn in the chest or strapped on the back
(`RigOcto.java:323` `onBack`).

**Where it lives in the lore** (`docs/vault/Live/Lore.md`):
- line 222, *The Mad Tinkerer's operation*: "A fighter who beats his test unit wakes on his table as an **android**". He
  already puts machines into bodies, so an implant is his kind of work.
- line 230, *White plate and gunmetal*: "The Tinkerer's copy is gunmetal with the same cold lights: he worked from their
  drawings". The Core is Frostborn work by way of his drawings.
- line 1514, *The steam work harness, and what the steam towns gave the Octo Core*: "The steam towns never had the
  drawings for the Octo Core, so they could never build one." So the implant is his drawings, never steam-town work.
- line 1402: "A Tinkerer works a bench in the steam towns, where the old hands still remember the Mad Tinkerer's touch."
- line 69, *How power is seen*: "Only the Tinkerer's androids burn with no aura at all." The implant must not make a
  player an android or take their aura.
- `RigOcto.java:58`: "Frostborn Rig tech, the Mad Tinkerer's copy of what a symbiote's tendrils do: plates and pistons,
  nothing grown or alive." The implant stays machine; the "absorb" is plates folding in, not flesh.

**(new) lore placement**, appended to Lore.md after line 1514 for Andy's OK:

> **The Core set in the chest** (new) (Claude's placement for Andy's Octo Reactor draft, 2026-12-06; for Andy to
> approve). The Mad Tinkerer did not stop at an Octo Core to be worn. On the table where he rebuilds fighters into
> androids he learned to set its reactor straight into a living chest, with the suit left off, so that the arms come out
> of the body itself. A Tinkerer who has worked long enough at the bench can do the same with a reactor of their own
> making: pressed to the breastbone it folds its plates away and sinks in, and from then on the wearer's own chest is the
> Core. It is still Frostborn work and not flesh. It does not dim the wearer's aura or make them one of his androids, but
> folk who see the lit plate under an open shirt call them more made than flesh. The steam towns, who never had the
> drawings, will not touch one.

**What we have to build with** (all seen, see *Confirmed*):
- `Rig.core(Player)` (`Rig.java:328`) is the one place that finds a player's Core: the chest slot, then the Octo Core
  on the back. 58 calls go through it, so an implanted reactor added there reaches charge, Mind, levels, HUD and every
  Octo move at once.
- `RigOcto` already treats "the Core somewhere that isn't the chest slot" as a case: `onBack` / `strapped`
  (`RigOcto.java:323-335`). The implant is a third case beside them.
- The look is done: `RigOctoClient.onReactor` (`:447`) and `MOUNT_FRONT` (`:202`), `RigSuit` drawing the reactor alone
  (`:459`), and `overArmour` (`:464`) standing the reactor out over a chestplate.
- `Prosthetics` (`src/main/java/com/jaymospowers/core/Prosthetics.java`) is the pattern for "use an item on yourself and
  it becomes part of you": `fit`, `fitOther` (another player fits it), `fitFrom` (a villager fits it while you're
  downed), drops off when no longer fitting. Rig limbs are already prosthetics (`rigMask`, `RIG_ARM_ITEM`).
- `RigSuitUp` (four suit-up animations, plate by plate) and `RigSuit`'s per-plate build ages: the "sinks in" animation is
  a suit-up run backwards into the chest.
- Kingdoms: `TinkerPerks` (perk keys `tink_*`, `TinkerPerks.java:107`), `trees/TinkererTree` (the free cell is row 3,
  column 4: Pup is row 3 col 3, Hound row 4 col 4), `KingdomsCompat.tinkerer` on the Powers side
  (`KingdomsCompat.java:902`), already used by `RigOcto.canBuild`.
- `GearTalk` (Kingdoms) already has "more Frostborn work than flesh" lines (`GearTalk.java:67`, `:219`); Andy's ruling,
  Decisions.md line 945: "Only Rig limbs count as a player's Frostborn work".
- Recipes: the Octo Core tank is a grid recipe (`data/jaymospowers/recipe/rig_octo_tank.json`), every other Rig piece
  comes only from the Rig Forge.

**The three rules for living things**: not an animal, plant or way of life. Doesn't apply.

**Obstacles.**
- *Sync.* A Core's charge, XP and Mind are data components on its `ItemStack` and get changed in place (e.g.
  `RigCharge`). In the chest or a Baubles slot the inventory syncs that for free. Held in a player attachment it won't:
  the attachment only syncs when it's set again. The implant needs its own "changed? send it" check each tick (or a few
  ticks), or the HUD and other players see stale charge.
- *Full set.* `Rig.fullSet` (`Rig.java:318`) checks the chest slot for the Core. With an implant, the Helm + Arms +
  Thrusters + reactor should count (Andy to confirm, Q4), so `fullSet` and `wears(player, CORE)` callers need the
  implant too.
- *Six direct chest-slot reads* that skip `Rig.core`: `RigOcto.java:334`, `RigOctoPlate.java:85`, `Rig.java:329`,
  `RigOctoClient.java:468, 801, 845, 914`. Each needs a look.
- *Death.* Prosthetics drop with the body. An implant probably shouldn't (Q3).
- *Other tracks.* `RigOcto*` and `RigOctoClient` are the Octo Harness picks' files (`docs/OctoHarness-Plan.md`); check
  `Live/Agents/` for an owner before building.

### Roadmap (by what players notice first)

1. **Simplest first step: the reactor and the implant, look only from today's code.** New item `rig_octo_reactor`
   (grid recipe, Q1). A Tinkerer with the perk sneaks and uses it on themselves: a short plates-fold-in animation, and the
   reactor goes into a new attachment `RigImplant.CORE` (an Octo Core stack: Mind, charge, XP, grade all on it as now).
   `Rig.core` returns it when the chest slot holds no Core; `RigOctoClient.onReactor` and `RigSuit` draw the reactor and
   front-mounted arms from it. All Octo menu entries work. *Check:* build; in creative, implant, open the Rig menu, arms
   out, charge drains and the HUD follows; a chestplate worn over it shows the reactor through (`overArmour`).
2. **Sync and full set.** The tick check that resends the implanted stack when its charge/XP/Mind change; `fullSet` and
   the six direct reads take the implant. *Check:* second client sees the same charge; full set flies with an implant.
3. **Taking it out and death** (Q3): a Tinkerer sneak-uses an empty hand at a Rig Forge to draw it out as an item (its
   Mind and level kept). *Check:* implant, die, respawn: per Q3.
4. **Tinkerer tree perk** `tink_implant` in `TinkererTree` (row 3, col 4, level 15, 1 rank, cost 3 suggested): who may
   implant. A Tinkerer implants another player too, the way `Prosthetics.fitOther` works (Q5). *Check:* a non-Tinkerer is
   refused with a line saying who can do it.
5. **Folk notice it**: `GearTalk` counts an implant as Frostborn work (hidden under a shown chestplate unless the villager
   notices, as limbs are). *Check:* talk to a villager bare-chested with an implant.
6. **Grade by absorbing** (Q2, reading B below): pressing a newly forged Octo Core to your chest folds it into the
   reactor and lifts the implant to that Core's grade (Forge grades, `RigOcto.grade`, `RigTiers`).
7. **Lore, lang, model, JEI**: the reactor's item model (the `core` plate of `RigSuitMesh` as an icon), tooltips, the
   Lore paragraph once approved.

## 2. The sceptic

**Assumptions that might be wrong.**
- "absorbing a new rig" reads two ways (Q2): (A) the reactor *is* the new rig, and using it on yourself is the absorb;
  (B) the implanted reactor absorbs another rig (a newly forged Octo Core) fed to it. The plan builds A first and offers
  B as how it grows.
- "craftable" may mean a crafting table or just "made". Every Rig piece except the tank is Forge-only (Q1).
- "like the rig core that the octaworms come out of": I took "octaworms" to mean the Octo Core's arms. If he meant
  something else (a new set of arms, worm-like and flexible), this whole plan is off. Not a code word anywhere I searched.
- That it's *only* for Tinkerers to implant. The Octo Core today is also built by web slingers (`RigOcto.canBuild`).

**Clashes.**
- Decisions.md line 737 (2026-11-18): Andy left out "cores in old chests". So the Octo Reactor must not go in loot
  tables.
- Lore line 1514 and Decisions (2026-12-03, `OctoHarness-Plan.md` E2): "only steam, not sold by the tinkerer" is about
  the steam harness, not this; but steam towns must not make or sell the reactor (the lore paragraph says so).
- Decisions line 945: "Only Rig limbs count as a player's Frostborn work." An implant is Frostborn work in a player that
  isn't a limb, so either the ruling grows to "Rig limbs and the implant", or folk never notice it. Andy's call (Q6).
- Overlap with what's already there: the back-slot strap (B5) and the plate-built Core (`RigOctoPlate`, D2) both exist
  to let you wear a chestplate with the Octo Core. The implant does the same, and frees the back slot too. Worth asking
  whether it replaces either for Tinkerers or sits beside them (Q7).

**Risks.**
- *Balance:* a free chest slot and back slot plus the whole Octo kit. Today the Octo Core is 6 armour in the chest slot
  (`Rig.CORE_ARMOR`); an implant gives up those 6 for whatever chestplate you wear. Suggest: no armour from the reactor,
  and no Core-only "park the suit" entry (`CORE_ONLY`) since there's nothing to park.
- *Can't take it off:* a player who regrets it needs a clear way out (step 3), or it's a trap.
- *Two Cores at once:* an implant plus an Octo Core in the chest or back slot. Suggest refusing a second Core while
  implanted (Q4).
- *Lag:* one extra stack compare per implanted player per tick: negligible.
- *Too big for one PR:* steps 1-2 are one PR (Powers), 3-5 a second (Powers + Kingdoms), 6-7 a third.

**Missed opportunities.**
- The Mad Tinkerer's road wares (`tinker/TinkererWares`, sells `rig_core` at `TinkererWares.java:44`) and his lab
  could sell the reactor or do the implant for non-Tinkerers for a price, as he rebuilds fighters on his table.
- Androids (`ZFighterAndroid.android`) already are his machines; an android Tinkerer could implant with no perk.
- The Bio-built's absorb (`HeritageHold`, `BioAbsorbPose`) is a ready "body takes something in" pose, but it's flesh
  engulfing; the lore says the Core is "nothing grown or alive", so I'd use a reversed suit-up instead.

## 3. Keep what works

Must stay as it is:
- `Rig.core` order: chest slot first, then back slot (`Rig.java:328-335`). The implant goes *last*, so nothing wearing a
  Core today changes.
- The hidden-Core look (`RigOctoClient.onReactor`, `MOUNT_FRONT`), the strap and plate cases (`throughChest`,
  `overArmour`), `RigSuit`'s reactor-only draw (`:449-466`).
- Every Octo menu entry, cost and level in `RigOcto` (numbers at `:109-193`).
- Forge-built Octo Cores, their grades and the hold (`RigOctoWork`, `RigOctoHoldMenu`): the implant reuses the same stack,
  so its hold, tank and grade come with it.

What holds it back: the Core is assumed to be an inventory item (sync, `fullSet`, the six direct reads).

Focused changes, in order:
1. New `rig/RigImplant` (Powers): `CORE` attachment (ItemStack codec, persistent, synced to all), `of(Player)`,
   `implanted(Player)`, `implant(ServerPlayer patient, ItemStack)`, `remove(ServerPlayer)`, `tick` for the resend.
2. `Rig.core`: after `RigOcto.onBack`, `RigImplant.of(player)`.
3. `RigOcto`: an `implanted(Player)` beside `strapped`; `wears` unchanged (it goes through `Rig.core`).
4. `RigOctoClient.onReactor`: true when implanted; `overArmour` true when implanted with a shown chestplate.
5. `Rig.fullSet` / `Rig.wears(player, CORE)`: count the implant (if Q4 says yes).
6. New item `rig_octo_reactor` registered beside the Octo Core in `RigOcto.init` (or `Rig`), recipe JSON, lang in
   `lang/parts/rig_octo.json`, model.
7. Kingdoms: `TinkerPerks.IMPLANT = "tink_implant"`, `TinkererTree` row 3 col 4, and a `KingdomsCompat.implanter(player)`
   reflection call on the Powers side beside `tinkerer`.
8. Kingdoms `GearTalk`: the implant in `frostborn(Look)`.

## 4. Decide like a specialist

**How it's made** (Q1). Factors: Andy's word "craftable", one place for Rig gear, class gating, cost to build.
- *Grid recipe* (like the tank): matches "craftable"; anyone can make one, the gate is who can implant. Cheapest.
- *Rig Forge pick*: where every other Rig piece is made; paint, frame and grade set as for the Core; Forge cost scaling.
  More work in `RigForgeBlock`/`RigForgeScreen`.
- *Tinkerer at a station* (`Tinkerers`' sneak-and-use): very Tinkerer, but hidden; nobody finds it.
- **Pick: grid recipe** of Rig Salvage, pistons, iron and a redstone block (the reactor's charge), result an uncharged
  reactor. Changes if Andy wants it painted/graded like the Core: then the Forge.

**What "absorbing a new rig" means** (Q2). Factors: his words, fun, Forge grades staying useful.
- *A*: use the reactor on yourself, it folds in. Simple, reads as the whole ask.
- *B*: the implant absorbs a forged Octo Core to take its grade and arms. Keeps the Forge and grades meaningful.
- **Pick: A first, B as step 6.** Changes if he meant only B (then the reactor is useless until fed a Core).

**Who can implant** (Q5). **Pick: a Tinkerer with the perk, on themselves or on another player**; the Mad Tinkerer
does it for anyone for a price. Changes if he wants it Tinkerer-only, never for others.

## 5. Check your own draft

Against Andy's words: "new item" = the Octo Reactor; "and ability" = the Implant perk; "for Tinkerer" = perk on the
Tinkerer tree; "like the rig core that the octaworms come out of" = the reactor `onReactor` draws; "when you hide the
chest piece, that single core" = the reactor-only look; "craftable" = Q1; "implanted through the chest" = the
attachment and the front mounts; "by absorbing a new rig" = Q2. Nothing left out; two readings flagged, not decided.

**Confirmed** (seen):
- `Rig.core` and its fallback, `Rig.java:328-335`; `Rig.fullSet`, `:318`; `CORE_ARMOR = 6`, `:63`.
- `RigOcto.onBack/strapped/make/stack/canBuild`, `RigOcto.java:323-363`; "nothing grown or alive", `:58`.
- `RigOctoClient.onReactor/throughChest/overArmour`, `:447-470`; `MOUNT_FRONT`, `:202`; reactor draw `RigSuit.java:459`.
- `HiddenArmor.hidden`, `src/main/java/com/jaymospowers/core/HiddenArmor.java`.
- `Prosthetics` fit/fitOther/fitFrom (javadoc and method list).
- 58 `Rig.core(` calls; the six direct chest reads listed above (grep).
- `TinkererTree` cells; `TinkerPerks` keys `tink_*`; `KingdomsCompat.tinkerer` at `:902`.
- Lore.md lines 69, 222, 230, 1402, 1514; Decisions.md lines 737, 945.
- Recipes: only `rig_octo_tank.json`, `rig_forge.json`, `rig_stand.json`, `salvage_rack.json` among Rig recipes.
- `TinkererWares` sells `jaymospowers:rig_core` (`TinkererWares.java:44`).

**Assumed or inferred**:
- "octaworms" = the Octo Core's arms (no such word in code, Lore or Decisions).
- An ItemStack-holding attachment doesn't resync when the stack is changed in place (how Fabric attachments work in
  general; not checked against the 26.3 sources).
- Row 3 col 4 is free on the Tinkerer's tree (from `TinkererTree` and `MarksmanTree`; `WarExtras` uses col 3 rows 1-2;
  didn't check other trees that might share the Workshop page).

**Not checked**:
- No build or game run (a plan only).
- Whether any running agent owns `RigOcto*` files right now (only the Agents folder names were listed).
- How Baubles back-slot stacks sync today (taken as working because the strap ships).

## Questions for Andy

1. **How is the reactor made?** Grid recipe (anyone crafts, Tinkerers implant) / at the Rig Forge / Tinkerer at a
   station. *Recommend: grid recipe.*
2. **"absorbing a new rig"**: (A) using the reactor on yourself *is* the absorb, or (B) the implant absorbs a forged Octo
   Core to take its grade? *Recommend: A now, B later as the way it grows.*
3. **Death and removal**: stays in you through death? And who takes it out? *Recommend: stays through death; a Tinkerer
   draws it out at a Rig Forge, Mind and level kept.*
4. **Is it the suit's Core?** With Helm, Arms and Thrusters on, does the implant make a full set (flight, Unibeam)? And
   no second Core while implanted? *Recommend: yes to both.*
5. **Who can implant?** Tinkerer on self only / also on other players / the Mad Tinkerer for a price. *Recommend: all
   three.*
6. **Do folk notice it** (Decisions 945 says only Rig limbs count as a player's Frostborn work)? *Recommend: yes, when
   the chest isn't covered.*
7. **Beside or instead of** the back-slot strap and the plate-built Core, for Tinkerers? *Recommend: beside.*
8. **Names**: "Octo Reactor" for the item, "Implant" for the perk? And approve the lore paragraph above.
