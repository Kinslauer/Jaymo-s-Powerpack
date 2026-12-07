# Reactor Implant: plan (Andy's answers in; built 2026-12-07, see the end)

Andy, 2026-12-06: "I'd like to draft a new item and ability for Tinkerer, like the rig core that the octaworms come out
of. When you hide the chest piece, that single core should be craftable and implanted through the chest by absorbing a
new rig."

What he's pointing at already exists as a look: hide a worn Octo Core with the inventory's eye button and the suit's
plates go, the reactor stays lit on the chest, and the four arms come out of it
(`src/client/java/com/jaymospowers/client/rig/RigOctoClient.java:447` `onReactor`, mounts `MOUNT_FRONT` at `:202`;
`RigSuit.java:459` draws the reactor alone). He wants that reactor to be a thing of its own: made, then put *into* the
Tinkerer's chest, so it's part of the body rather than a worn piece.

Andy, 2026-12-06, on the look: "Yes the octo arms, the model needs four thin panels that wrap around the chest to the
back to form the arms, the arms should NOT come from the front." So the reactor stays on the front, four thin panels run
from it to the back (the upper pair over the shoulders, the lower pair round the ribs), and the arms come out of the back where the panels meet, at the Octo Core's own back
mounts (`MOUNT`, `RigOctoClient.java:199`), never from the front mounts (`MOUNT_FRONT`, `:202`) today's hidden look uses.

### The look (Andy's ruling)

Preview (turnable 3D, the code's own pixels, arm poses by eye): https://claude.ai/artifact/CpMgSojvEcbP2hwaGsfXz6

Body bone pixels: the torso is x -4..4, y 0..12 (down), z -2..2 (front is -z). The reactor plate is at x -1.5..1.5,
y 1.5..4.5, z -3.8..-2.8 (`tools/gen_rig.py:506-507`, the `core` plate). The back mounts are x ±2.5, y 2.5 (upper) and
8.5 (lower), z 3.0 (`MOUNT`).

Four thin panels (about 1 px wide, 0.3 px thick, gunmetal with one lit seam each, the reactor's light), one per arm:
- **Upper pair, over the shoulders** (Andy, 2026-12-06: "The upper should definetly go over shoulder"): from the
  reactor's upper corners up the chest to the top of the torso (x about ±2.4), over the top face between the neck and
  the player's arm, and down the shoulder blade to the upper back mount. They never pass under the player's arm, so the
  arm can't clip them.
- **Lower pair, round the sides**: from the reactor's lower corners down and out across the ribs, round the flank
  (y about 7), up to the lower back mount. The player's arm sits flush on the torso, so this side strip is hidden under it
  and can clip when the arm swings in; drawing it 0.3 px off the skin and thin keeps that small. (The over-the-shoulder
  route isn't open to the lower pair.)
- Each panel is a front strip, a top or side strip and a back strip, lying 0.3 px off the skin (and `OVER_ARMOUR` further out
  when drawn over a chestplate), so it hugs the torso and doesn't clip the arms swinging. At each back mount the panels
  end in the arm's socket, and the arm unfolds from there exactly as a worn Octo Core's does.
- A top-grade Core's middle pair (`MOUNT[4..5]`, y 5.5) gets two more panels round the sides like the lower pair, only when it has six arms.
- The panels draw whenever the reactor shows without the suit's plates: implanted, and (Q9) the hidden Octo Core too.

Names (Andy, 2026-12-07): the item is the **Reactor Implant**; the Tinkerer's ability is **Implant** (a Tinkerer tree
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

> **The Core set in the chest** (new) (Claude's placement for Andy's Reactor Implant draft, 2026-12-06; for Andy to
> approve). The Mad Tinkerer did not stop at an Octo Core to be worn. On the table where he rebuilds fighters into
> androids he learned to set its reactor straight into a living chest, with the suit left off. Four thin bands run from it to the back,
> two over the shoulders and two round the ribs, and the arms unfold from where they meet between the shoulder blades. A Tinkerer who has worked long enough at the bench can do the same with a reactor of their own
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
- Half the look is done: `RigOctoClient.onReactor` (`:447`) and `RigSuit` drawing the reactor alone (`:459`), and
  `overArmour` (`:464`) standing the reactor out over a chestplate. The arms on the back mounts (`MOUNT`) are what a worn
  Octo Core already uses. New: the four panels, and pointing the reactor case at `MOUNT` instead of `MOUNT_FRONT`.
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
  Thrusters + reactor should count (Andy: yes, answer 4), so `fullSet` and `wears(player, CORE)` callers need the
  implant too.
- *Six direct chest-slot reads* that skip `Rig.core`: `RigOcto.java:334`, `RigOctoPlate.java:85`, `Rig.java:329`,
  `RigOctoClient.java:468, 801, 845, 914`. Each needs a look.
- *Death.* Prosthetics drop with the body. The implant doesn't (answer 3): it stays, and is cut out with a blade from the corpse screen.
- *Other tracks.* `RigOcto*` and `RigOctoClient` are the Octo Harness picks' files (`docs/OctoHarness-Plan.md`); check
  `Live/Agents/` for an owner before building.

### Roadmap (by what players notice first)

1. **Simplest first step: the reactor and the implant.** New item `reactor_implant` (for this first step a creative-tab
   item; its notebook drawing is step 4). A Tinkerer with the perk sneaks and uses it on themselves: a short plates-fold-in animation, and the
   reactor goes into a new attachment `RigImplant.CORE` (an Octo Core stack: Mind, charge, XP, grade all on it as now).
   `Rig.core` returns it when the chest slot holds no Core; `RigSuit` draws the reactor, `RigOctoClient` draws the four
   panels (upper pair over the shoulders, lower round the sides; new parts in its layer, beside the arm parts at `:264-283`) and the arms from the back mounts.
   All Octo menu entries work. *Check:* build; in creative, implant, open the Rig menu, arms out, charge drains and the
   HUD follows; third person from the front shows the reactor and panels and no arm roots, from the back the panels meet
   at the arm sockets; a chestplate over it shows the reactor and panels on top (`overArmour`); arms swing without the
   panels clipping the player's arms.
2. **Sync and full set.** The tick check that resends the implanted stack when its charge/XP/Mind change; `fullSet` and
   the six direct reads take the implant. *Check:* second client sees the same charge; full set flies with an implant.
3. **Death and cutting it out** (Andy: stays through death, "but you can extract it like you can prosthetic limbs with
   something sharp", "an option for removal along side arms legs and head in the corpse search screen", on "any body,
   alive or dead"). The implant stays on the player through death (attachment `copyOnDeath`). Kitchen's corpse search
   screen (`CorpseLootMenu`, its cut-off row `PARTS` at `:133` and `pickCut`, `CorpseEntity.java:5683`) gets a sixth
   choice, the reactor, on any body that has one: a downed player, a dead player's corpse, an implanted NPC. Picked, it is
   cut out with a held blade the same way a limb is, and drops as the Reactor Implant with its Mind, level, charge and
   grade. A dead player's corpse carries a mark that the reactor was in it; cut out there, it is taken off the living
   player too (they respawned with it and lose it), otherwise they keep it. Kitchen reaches Powers through its compat
   classes, as `CorpseFitted` (Andy, 2026-12-01: "so i couldnt extract the cybernetic arm") does for Rig limbs.
   *Check:* implant, get downed, a second player cuts it out from the search screen; implant, die, cut it from the
   corpse: gone from the respawned player; implant, die, leave the corpse: still there on respawn.
4. **The notebook and the perk.** Made the way the researched gadgets are (Andy: "It should be crafted like those"):
   a new entry in Kingdoms' `tinker/Mimic` with its parts (`cost(...)`, suggest Rig Salvage, pistons, iron, a redstone
   block), studied in the notebook (`MimicStudy`) and built with the Build button at a bench (`MimicBench`: a tinkering
   station, crafting table or smithing table nearby). Studied by watching an Octo Core's arms in use, or by working on
   one (Andy picked "Study an Octo Core"); `Mimic`'s study sources today are power ids and mob types, so it needs a third
   kind of source, "an Octo Core seen at work". The Mad Tinkerer sells it and teaches the drawing for silver, only to
   Tinkerers, as with the gadgets. **Implant** perk `tink_implant` in `TinkererTree` (row 3, col 4, level 15, 1 rank, cost 3
   suggested): who may implant, on themselves or another player (as `Prosthetics.fitOther`). The Mad Tinkerer implants
   anyone, Tinkerer or not, for a price (his talk menu). *Check:* study by watching, build at a crafting table; a
   non-Tinkerer can't build or implant; the Mad Tinkerer's service works for a non-Tinkerer.
5. **Folk notice it** (Andy: yes, when uncovered): `GearTalk` counts an implant as Frostborn work (hidden under a shown
   chestplate unless the villager notices, as limbs are). This widens the 2026-11-24 ruling "Only Rig limbs count". *Check:* talk to a villager bare-chested with an implant.
6. **One look for the hidden Octo Core** (Andy, Q9: yes): hiding a worn Octo Core draws the same panels and back arms;
   `MOUNT_FRONT` goes out of use. *Check:* hide a worn Octo Core: same as the implant.
7. **Grade by absorbing** (Andy: A now, B later): pressing a newly forged Octo Core to your chest folds it into the
   reactor and lifts the implant to that Core's grade (Forge grades, `RigOcto.grade`, `RigTiers`).
8. **Lore, lang, model, JEI**: the reactor's item model (the `core` plate of `RigSuitMesh` as an icon), tooltips, the
   Lore paragraph once approved.

## 2. The sceptic

**Assumptions that might be wrong.**
- "absorbing a new rig" reads two ways (Q2): (A) the reactor *is* the new rig, and using it on yourself is the absorb;
  (B) the implanted reactor absorbs another rig (a newly forged Octo Core) fed to it. The plan builds A first and offers
  B as how it grows.
- "craftable" may mean a crafting table or just "made". Every Rig piece except the tank is Forge-only (Q1).
- Andy confirmed "octaworms" are the Octo Core's arms.
- That it's *only* for Tinkerers to implant. The Octo Core today is also built by web slingers (`RigOcto.canBuild`).

**Clashes.**
- Decisions.md line 737 (2026-11-18): Andy left out "cores in old chests". So the Reactor Implant must not go in loot
  tables.
- Lore line 1514 and Decisions (2026-12-03, `OctoHarness-Plan.md` E2): "only steam, not sold by the tinkerer" is about
  the steam harness, not this; but steam towns must not make or sell the reactor (the lore paragraph says so).
- Decisions line 945: "Only Rig limbs count as a player's Frostborn work." An implant is Frostborn work in a player that
  isn't a limb, so either the ruling grows to "Rig limbs and the implant", or folk never notice it. Andy: folk notice it when uncovered (answer 7).
- Overlap with what's already there: the back-slot strap (B5) and the plate-built Core (`RigOctoPlate`, D2) both exist
  to let you wear a chestplate with the Octo Core. The implant does the same, and frees the back slot too. Worth asking
  whether it replaces either for Tinkerers or sits beside them. Andy: beside (answer 8).

- Andy's look ruling against his earlier words: the hidden Octo Core puts its arms on the reactor's front because he said
  "the reactor core stays visible drawn and the arms should extend from that too" (`RigOctoClient.java:87-89`). Today he
  says "the arms should NOT come from the front". The plan follows today's words for the implant; whether the hidden
  Core changes too: Andy says yes (answer 9).

**Risks.**
- *Balance:* a free chest slot and back slot plus the whole Octo kit. Today the Octo Core is 6 armour in the chest slot
  (`Rig.CORE_ARMOR`); an implant gives up those 6 for whatever chestplate you wear. Suggest: no armour from the reactor,
  and no Core-only "park the suit" entry (`CORE_ONLY`) since there's nothing to park.
- *Can't take it off:* a player who regrets it needs a clear way out (step 3), or it's a trap.
- *Two Cores at once:* an implant plus an Octo Core in the chest or back slot. Suggest refusing a second Core while
  implanted. Andy: refuse it (answer 4).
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
- The hidden-Core reactor (`RigOctoClient.onReactor`), the strap and plate cases (`throughChest`, `overArmour`),
  `RigSuit`'s reactor-only draw (`:449-466`). (The hidden Core's front-mounted arms are the one thing Andy's ruling does
  change: answer 9.)
- Every Octo menu entry, cost and level in `RigOcto` (numbers at `:109-193`).
- Forge-built Octo Cores, their grades and the hold (`RigOctoWork`, `RigOctoHoldMenu`): the implant reuses the same stack,
  so its hold, tank and grade come with it.

What holds it back: the Core is assumed to be an inventory item (sync, `fullSet`, the six direct reads).

Focused changes, in order:
1. New `rig/RigImplant` (Powers): `CORE` attachment (ItemStack codec, persistent, synced to all), `of(Player)`,
   `implanted(Player)`, `implant(ServerPlayer patient, ItemStack)`, `remove(ServerPlayer)`, `tick` for the resend.
2. `Rig.core`: after `RigOcto.onBack`, `RigImplant.of(player)`.
3. `RigOcto`: an `implanted(Player)` beside `strapped`; `wears` unchanged (it goes through `Rig.core`).
4. `RigOctoClient`: `onReactor` true when implanted; `overArmour` true when implanted with a shown chestplate; the
   implant's arms pose from `MOUNT` (not `MOUNT_FRONT`, so `front` stays false at `:424` and `:1078`), and the panels drawn
   in `submit` (`:1049`) whenever the reactor shows alone.
5. `Rig.fullSet` / `Rig.wears(player, CORE)`: count the implant (Andy: yes, answer 4).
6. New item `reactor_implant` registered beside the Octo Core in `RigOcto.init` (or `Rig`), recipe JSON, lang in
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
- *A notebook gadget* (`MimicBench`): how the Tinkerer already builds what they've studied.
- **Andy's pick: like the researched gadgets** (the notebook's Build button). Not a grid recipe and not the Forge.

**What "absorbing a new rig" means** (Q2). Factors: his words, fun, Forge grades staying useful.
- *A*: use the reactor on yourself, it folds in. Simple, reads as the whole ask.
- *B*: the implant absorbs a forged Octo Core to take its grade and arms. Keeps the Forge and grades meaningful.
- **Andy's pick: A now, B later** (step 7).

**Who can implant.** **Andy's pick: all three**: a Tinkerer with the perk, on themselves or another player, and the Mad
Tinkerer for anyone, for a price.

## 5. Check your own draft

Against Andy's words: "new item" = the Reactor Implant; "and ability" = the Implant perk; "for Tinkerer" = perk on the
Tinkerer tree; "like the rig core that the octaworms come out of" = the reactor `onReactor` draws; "when you hide the
chest piece, that single core" = the reactor-only look; "craftable" = Q1; "implanted through the chest" = the
attachment; "by absorbing a new rig" = Q2. His second message: "the octo arms" = confirmed; "four thin panels that wrap
around the chest to the back to form the arms" = *The look*; "the arms should NOT come from the front" = back mounts only; "The upper should definetly go over shoulder" = the
upper pair's route in *The look*. Nothing left out; two readings flagged, not decided.

**Confirmed** (seen):
- `Rig.core` and its fallback, `Rig.java:328-335`; `Rig.fullSet`, `:318`; `CORE_ARMOR = 6`, `:63`.
- `RigOcto.onBack/strapped/make/stack/canBuild`, `RigOcto.java:323-363`; "nothing grown or alive", `:58`.
- `RigOctoClient.onReactor/throughChest/overArmour`, `:447-470`; `MOUNT`, `:199`, `MOUNT_FRONT`, `:202`, picked at
  `:424` and `:1078`; arm parts built at `:264-283`; reactor draw `RigSuit.java:459`; reactor plate `tools/gen_rig.py:506`.
- `HiddenArmor.hidden`, `src/main/java/com/jaymospowers/core/HiddenArmor.java`.
- `Prosthetics` fit/fitOther/fitFrom (javadoc and method list).
- 58 `Rig.core(` calls; the six direct chest reads listed above (grep).
- `TinkererTree` cells; `TinkerPerks` keys `tink_*`; `KingdomsCompat.tinkerer` at `:902`.
- Lore.md lines 69, 222, 230, 1402, 1514; Decisions.md lines 737, 945.
- Recipes: only `rig_octo_tank.json`, `rig_forge.json`, `rig_stand.json`, `salvage_rack.json` among Rig recipes.
- `TinkererWares` sells `jaymospowers:rig_core` (`TinkererWares.java:44`).

**Assumed or inferred**:
- An ItemStack-holding attachment doesn't resync when the stack is changed in place (how Fabric attachments work in
  general; not checked against the 26.3 sources).
- Row 3 col 4 is free on the Tinkerer's tree (from `TinkererTree` and `MarksmanTree`; `WarExtras` uses col 3 rows 1-2;
  didn't check other trees that might share the Workshop page).

**Not checked**:
- No build or game run (a plan only).
- Whether any running agent owns `RigOcto*` files right now (only the Agents folder names were listed).
- How Baubles back-slot stacks sync today (taken as working because the strap ships).

## Andy's answers (2026-12-06/07, through the app)

1. **Making it**: "It should be crafted like those" (the gadgets from researching powers): a notebook gadget, studied,
   then built at a bench (step 4).
2. **"absorbing a new rig"**: A now (using it on yourself is the absorb), B later (a forged Octo Core raises its grade).
3. **Death and removal**: stays through death, "but you can extract it like you can prosthetic limbs with something
   sharp"; "an option for removal along side arms legs and head in the corpse search screen"; on any body, alive or dead
   (step 3).
4. **Full set**: yes, it's the suit's Core; a second Core is refused while implanted.
5. **Who implants**: a Tinkerer on self or others, and the Mad Tinkerer for anyone, for a price.
6. **Learning it**: study an Octo Core (watch it used or work on one); the Mad Tinkerer also teaches it.
7. **Folk notice**: yes, when no chestplate covers it.
8. **Beside** the back-slot strap and the plate-built Core, not instead.
9. **Hidden Octo Core**: yes, one look (step 6).
10. **Panels over a chestplate**: over it.
11. **Names**: item "Reactor Implant", perk "Implant".
12. **Look**: arms only from the back; four thin panels, the upper pair over the shoulders, the lower pair round the
    ribs.

Still open: the lore paragraph "The Core set in the chest" isn't marked approved yet (Andy answered that question with
the name and the corpse-screen removal instead).

## Built (2026-12-07)

Every roadmap step is in, plus Andy's late ruling: "At a certain might threshold 50+ you can rip it out of a living enemy
during a grab" (in the grapple, use without sneaking, Kingdoms Might 50 or more).

- Powers: `rig/RigImplant` (item, the `rig_implant` attachment and its synced copy, serials and the gone list, implant,
  absorb, body-menu cut-out, grab rip, Kitchen body hooks, Mad Tinkerer fee), `Rig.core`/`wearsAny`/`fullSet`/`seenWorn`,
  `RigOcto.onBack`, `RigItem.use`, `combat/Seize`, `KingdomsCompat.implanter`/`might`, `ZFighterAndroid` talk option.
- Client: `RigOctoClient` draws the four panels for an implant and for a hidden Octo Core; the arms always come from the
  back (`MOUNT_FRONT` is no longer used). Over a chestplate the panels are scaled out with the mounts.
- Kingdoms: `Mimic.REACTOR` (listed only with Powers), study from Octo arms out, `tink_implant` perk (row 3, col 4,
  level 15, 3 points), `MimicBench.implantFee`/`implantPrice`, gear talk through `Rig.seenWorn`.
- Kitchen: the search screen's cut list has a Reactor Implant row on any body that still has one, players' too.
- Departures from the plan, said here: the implant on another player needs them sneaking or downed (no consent rule was
  asked; this stops it being forced on someone walking by). The corpse doesn't draw the reactor. No JEI entry (the
  notebook isn't in JEI for any gadget).
