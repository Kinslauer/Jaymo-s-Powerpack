# The Los Perrito survivors: a machine faction from Butterfingers (plan, 2026-11-29)

Andy: "another faction in the future that fights the zombies and frostborn", built on Butterfingers
(https://www.curseforge.com/minecraft/mc-mods/butterfingers).

## Picking this up
- **Andy's picks page**: https://claude.ai/artifact/Vw5eUvSwjiZ66UuPmT83bf (private to Andy). Picks are in its database:
  `ArtifactData` `get` of collection `picks`, doc `andy`. Every pick is copied into the tables below.
- **Grab one patch, in its own worktree and branch.** Each patch lists the files it owns, so two can run at once without
  clashing. Run at most 2 at a time (`big-patch-tracks`). Patch 1 comes first, because the others depend on what it
  finds in the jar.
- **Before building anything a player meets**, follow `new-gameplay`. Questions Andy hasn't answered are under "Open
  questions": ask them instead of guessing.
- Lore goes in `docs/vault/Live/Lore.md` under *The future: Los Perrito*, marked `(new)`.

## What Butterfingers is (from its CurseForge page only; the jar hasn't been opened)
- By **VECTOR** (CurseForge account CEOofNEXTTECH), project id **1674395**. Latest is 0.8.7 (2026-11-29), with a file
  `vector-bots-0.8.7-fabric-26.3.jar`. It's needed on both server and client.
- **Licence**: custom EULA. Modpacks may include it if they **credit "VECTOR" and link the CurseForge page**. It forbids
  reuploading or mirroring the jar, and reusing its code, geometry or art in another project without written permission.
  So we depend on it and drive its machines from our code, and never copy them into ours.
- It adds **machines, not mobs**: no spawns, factions or structures of its own. All of them are drawn as runtime vector
  geometry.
  - **Defence**: Sentry Turret (tracks the nearest hostile, leads its shots, holds fire on friendlies), Missile Battery
    (aims at the thickest crowd, wants high ground), Spider Quad and Spider Quad Mortar (a walking turret: follow, guard
    or stay; hostile mobs target it), Security Camera, Surveillance Monitor, Camera Arm.
  - **Workers**: Servo Arm (moves items between two containers; also greets you, watches for fire, cleans), Field Hand
    (a farm bot on a dock).
  - **Mechs you ride**: CRADLE-FA, CRADLE-H, Night Jar, Night Jar Mk2. Their autocannon rounds pierce armour.
    (The jar says otherwise: the Nightjars are walking guns like the Spider Quad, not ridden; the ridden mechs are the
    Cradle, Cradle Vanguard, Cradle FA and Cradle H. See "What the jar says".)
  - **Rail**: an armoured train (locomotive seating four, plus cargo, gun and tail cars), Monorail, Station, Signal Relay
    Tower, Orbiting Dish.
  - **Worn**: the UDF Combat Jacket set (helmet, frame, shoulder gun rig, cell, ammo belt, rocket, visor helmet).

## Andy's picks
| Question | Pick |
|---|---|
| Who they are | **Los Perrito survivors, with the Omen pilots** |
| Where they're found | **The future only** |
| How they treat you | **Wary until you earn it** |
| The androids | **Enemies too**, so they fight the Warrior-born dead, the Frostborn troopers and the androids |
| The mod | **Add Butterfingers to the pack** |

Andy's answers (2026-11-29):
1. **Earning trust**: "you have to kill zombies or androids near them, or help them if they are in a fight."
2. **Holdouts**: "the holdouts make bases inside the buildings and have their own defended encampments with turrets and
   farms."
3. **Future only**: "ONLY FUTURE for all this. obviously a chrono can bring things back..." Every Butterfingers machine,
   for the faction and for players, exists only in the future. Something a Chrono carries back still works in the present.
4. **Recipes**: "they can stay", so the player-buildable machines keep Butterfingers' own recipes.
5. **Trade**: "yes, you should be able to trade with them for mechs and future tech." Once they trust you, survivors trade
   mechs and future tech, faction-only machines included.

| Machine | Faction fields it | Players build it |
|---|---|---|
| Sentry Turret, Missile Battery, Spider Quad, Cameras and Monitor, Servo Arm | yes | yes |
| Field Hand | no | yes |
| CRADLE-FA, CRADLE-H, Night Jar and Mk2, Armoured Train, Monorail and stations, Combat Jacket | yes | no |
| Cradle, Cradle Vanguard, Spider Quad Mortar, Control Pod, Terminal, Proximity Mine, Longhammer, Longknife, jacket upgrades and kits, machine kits (answer 7) | yes | no |

Nothing of Butterfingers shows in creative or JEI, like TaCZ (answer 8).

## What's in our future already (start here)
All in `src/main/java/com/jaymospowers/power/chrono/future/`. Read `docs/codemap/powers.md` for the rest.
- `Future`: the leap. `LosPerrito`, `FutureCities`, `FutureRuins`: the city itself.
- `FutureFerals`: the Warrior-born dead, packs of zombies and husks.
- `FutureTroopers`, `FutureTrooper`, `FutureRigs`, `FutureRig`: Frostborn troopers in Rigs, MCA people, in squads. They
  shoot travellers on sight.
- `FutureMachines`, `FutureAndroid`, `FutureMech`: android patrols and their mechs.
- `FutureOmens`, `FutureOmen`, `FutureOmenPilots`: the Omens (the red and the blue) and their pilots, who are MCA
  villagers.
- `FutureGuns`, `GunGear`, `MuzzleFlash`, `FutureWorky`, `FutureCars`.
- Lore: `docs/vault/Live/Lore.md`, *The future: Los Perrito*, *The three-sided war*, *The troopers*, *The last pilots*.

## Patches

### Patch 1: add the mod and read the jar (done 2026-11-29, see "What the jar says")
**Owns**: `build.gradle` (one `packMods` entry), the jar notes in this file.
- Find the CurseForge file id of `vector-bots-0.8.7-fabric-26.3.jar` and add it to `packMods` as
  `curse.maven:butterfingers-1674395:<file id>` with `cf: [1674395, <file id>]`, like the other cursemaven entries. Put
  a comment above it with the licence and the credit ("VECTOR", and the CurseForge link). Find out how the pack lists
  credits for the modpack and add it there too. Add `compileOnly` only if a later patch needs its classes.
- Open the jar and write down here, under "What the jar says": every entity, block and item id; how its turrets, the
  Spider Quad and the mechs choose a target (do they shoot any `Enemy`, anything `Monster`, or a tag?) and what counts as
  friendly; whether an NPC can ride a CRADLE, a Night Jar or the train; how the train and monorail are placed; its recipes;
  its config files; any API, events or tags meant for other mods.
- **Done when**: the build passes, and this file has the jar notes. Name anything the jar doesn't settle.

### Patch 2: the survivors as people (done 2026-12-02, see "What was built")
**Owns**: new classes `FutureSurvivors` (and `FutureSurvivor` if needed) in `power/chrono/future`, and their lang part.
Touches `FutureOmenPilots` only to share the pilot's MCA villager route, without changing what pilots do now.
- Survivors are MCA villagers when MCA and Kingdoms are present (as the pilots are), and plain villagers without them.
  They live in holdouts in the ruined city. The Omen pilots count as survivors.
- They fight the dead, the troopers and the androids, and those fight them back.
- **Wary until you earn it.** Trust is earned by killing the dead (zombies, husks) or androids near survivors, or by
  helping survivors who are in a fight. Until then they don't attack you, but won't trade with you or let you into a
  holdout. Work out the numbers (how near, how many kills, whether it's per holdout or for all survivors, whether
  hurting a survivor loses it) through `new-gameplay`, and write them here before building.
- **Holdouts** are bases inside the city's buildings, each with its own defended encampment: turrets and farms. This
  patch places the holdout (which buildings in `LosPerrito` / `FutureCities`, the camp around it, the farms) and puts
  survivors in it; patch 4 adds its machines.
- **Done when**: survivors live in holdouts, fight all three enemies, and trust is earned as Andy described.

### Patch 3: who the machines shoot (done 2026-12-02)
**Owns**: a new `compat/ButterfingersCompat` (by reflection, or a soft dependency, the way `SpellEngineCompat` is done),
plus any tags or mixins it needs.
- Make Butterfingers machines treat the future's dead, the Frostborn troopers and the androids as hostile, and the
  survivors, the pilots, the Omens and their owner as friendly. Use whatever patch 1 found it targets by.
- The pack has to work without the mod: nothing crashes or fails to load if Butterfingers is missing.
- **Done when**: a turret placed in the future shoots the three enemies and holds fire on survivors (written as a check
  in game for Andy, since dev runs only happen when he asks).

### Patch 4: holdout defences (done 2026-12-02)
**Owns**: the holdout building code from patch 2 (the part that places machines), and nothing else.
- Holdout encampments get Sentry Turrets, Missile Batteries on their high ground, Spider Quads on guard, Cameras with a
  Monitor inside, Servo Arms at the stores, and Field Hands working the farms. They're set up on the survivors' side.
- **Done when**: a holdout comes with its defences, and they fight the attackers.

### Patch 5: mechs, rail and the jacket (done 2026-12-02, except the line between holdouts)
**Owns**: new `FutureSurvivorMachines` in `power/chrono/future`.
- Survivors pilot CRADLE-FA, CRADLE-H and Night Jar / Mk2 mechs, and some wear the Combat Jacket. If patch 1 found NPCs
  can't ride them, work out the nearest thing with Andy (for example parked mechs a survivor climbs into when attacked).
  Patch 1 found: survivors can crew all four Cradles (`CradleDocks.board`), Nightjars aren't ridden (they walk beside
  the survivors like Spider Quads), and `ExoApi.dress` puts the jacket on an NPC.
- The armoured train and the monorail run between holdouts. Players may ride them once the survivors trust them.
- **Trade**: once trusted, survivors trade mechs and future tech (the faction-only machines too, the Combat Jacket, and
  future gear such as `FutureGuns`). Plan the trade list and prices with Andy through `new-gameplay`; the MCA villager
  route the pilots use may already offer a way to trade.
- **Done when**: these turn up with the survivors and fight on their side, and a trusted player can buy them.

### Patch 6: future only, and what players can build (done 2026-12-02)
**Done**: `compat/ButterfingersFuture` keeps every Butterfingers item and its tab out of creative and the search, and
drops the faction-only recipes (its `FACTION_ONLY` list, through `tinkering/Uncraftable`); `client/jei/ButterfingersHiddenJei`
hides all its items and recipes in JEI. **Left**: the player-buildable machines can still be crafted outside the future.
**Owns**: recipe data overrides for Butterfingers (`src/main/resources/data/<its namespace>/recipe/`), and a new
`compat/ButterfingersFuture` for the future-only rule. Don't edit `ButterfingersCompat` (patch 3's).
- **Future only.** Outside the future, no Butterfingers machine can be crafted, and none show in creative tabs or JEI.
  `armory/TaczGuns` does this for modern guns and is the example to follow. One a Chrono brings back from the future
  still places and works in the present.
- Players can build the Sentry Turret, Missile Battery, Spider Quad, Cameras and Monitor, Servo Arm and Field Hand, in the
  future, with Butterfingers' own recipes unchanged.
- Switch off the recipes for the CRADLEs, Night Jars, train, monorail and its parts, and the Combat Jacket set. Players
  get these only by trading with the survivors (patch 5).
- **Done when**: the player-buildable machines craft only in the future, and the faction-only ones can't be crafted
  anywhere. (Andy's answer 8 replaced "JEI shows the buildable ones in the future": JEI and creative show none, ever.)

## What was built (2026-12-02)
Andy asked for patches 2 to 6 to be finished ("finish them."), with Claude picking the numbers. All in one PR.

**Patch 2** (`FutureSurvivors`, `FutureHoldouts`; Kingdoms `ZFighterFolk.survivor`, `McaBridge.survivor`):
- Holdouts: one candidate spot per 256x256 square (seeded, so old worlds get them), 3 in 4 squares have one. Raised once
  when a player comes within 96 blocks and the ground there is ruined (`FutureRuins.done`). Core = the nearest roofed
  ground-floor room at street level (2 chests of stores, crafting table); camp = open street 5-16 blocks from it (fire,
  barricade ring of radius 6 with a gate toward the core, 4 lantern posts, 2 crop plots).
- 4-6 survivors each, half women; 60% carry a TaCZ gun (kept in 60 spare rounds at home), the rest a blade. They stay
  within 30 blocks of home and pick fights within 24. A holdout down to 2 takes in 2 newcomers, at most once a day.
- Trust, one score for all survivors, kept through death, from -30 to 48: kill within 32 blocks of a survivor = the dead
  1, trooper 2, android 3, war/android mech 6, +2 when a survivor was in that fight. 12 = trusted (trade, the core is
  open). Hurting one -6 (those near fight you for 30 s), killing one -20; below 0 = marked, shot on sight.
- Strangers who walk into the core are pushed back out with a line.

**Patch 3** (`compat/ButterfingersCompat`, `mixin/butterfingers/ButterfingersFoeMixin`): `isFoe` says yes to the
troopers and no to survivors and Omens, else Butterfingers' own rule. Androids, war mechs and troopers now also target
survivors and Butterfingers' walking guns and crewed Cradles.

**Patch 4** (`FutureHoldouts.defences`): 3 Sentry Turrets on the ring, a Missile Battery on a flat 3x3 of roof (placed
the way its item places it), a camera on a 2-high post over the camp and the monitor in the core, a Servo Arm at the
core, a Crop Bot dock and Crop Bot by the plots, 2 Spider Quads.

**Patch 5** (`FutureSurvivorMachines`): a Cradle FA or H 9 blocks out with a survivor boarded (`CradleDocks.board`,
post at the camp, radius 24), a Nightjar at half the holdouts, one survivor dressed by `ExoApi.dress`, and a 10-rail
siding with a Station block and the Locomotive. All of these are tagged as the holdout's and refuse untrusted players.
Trade (talk, "What have you got?") at trust 12: ammo 3-8 emeralds, Jacket parts and upgrades 10-36 emeralds (+0-4 Rig
Salvage), kits, mines, Control Pod, Terminal, relays, a TaCZ handgun for 20. At trust 30 also: Longknife 18+1,
Longhammer 32+3, Spider Quad Mortar 40+4, Nightjar 48+5 / Mk2 56+6, Cradle 48+6, Vanguard 56+7, FA 60+8, H 64+8,
Locomotive 48+6, cars 12-28, Monorail 40+4, Station 8. Stock per screen: ammo 16, gear 6, machines 2. Full list:
`FutureSurvivorMachines.WARES`.
**Not built**: the armoured train and monorail running *between* holdouts. Each holdout only has a siding with a
standing locomotive. A line between holdouts would need rail laid across the city; say if it's wanted.

**Patch 6** (`mixin/ButterfingersCraftMixin`, `ButterfingersFuture.mayCraft`): outside the future the crafting table,
the inventory grid and our Crafting Station show no result for any Butterfingers item.

**Unknown until tried in game**: whether placed turrets need ammo; how unowned Spider Quads and Nightjars behave; whether
the Crop Bot links to its dock; what `ExoApi.dress`'s two flags do and whether a jacketed survivor fires; whether the
locomotive item places without a player (if not, the entity is stood on the rail) and runs without a charge; whether
the Missile Battery places without a player; whether other crafting routes (autocrafters from other mods) skip the
future-only rule. Without MCA, survivors are plain villagers, who fight poorly.

**Androids as MCA people** (Andy, 2026-12-02: "yes"): `FutureAndroids` makes every future android an MCA villager, mostly
Earthling androids and 1 in 4 Bio-built (Andy: "some bio built, but mostly android earthlings") (Kingdoms `ZFighterFolk.android`), driven like the troopers; the old `FutureAndroid` body is the fallback.

## Open questions for Andy
The first five are answered (see "Andy's picks"). New ones from reading the jar:
6. **A mixin into Butterfingers' `isFoe`** for patch 3: "yes" (2026-11-29).
7. **The machines that weren't in the picks** (Cradle, Cradle Vanguard, Spider Quad Mortar, Control Pod, Terminal,
   Proximity Mine, Longhammer, Longknife, jacket upgrades and gun kits, machine kits): "all faction only, players can
   acquire and ride them but never build."
8. **No machine ever shoots a player**: "thats fine, and make all this unnacessbile though creative like tacz guns." So
   no Butterfingers item, tab or recipe shows in creative or JEI (done, `compat/ButterfingersFuture`,
   `client/jei/ButterfingersHiddenJei`).

## What the jar says
Read 2026-11-29 from `vector-bots-0.8.7-fabric-26.3.jar` (CurseForge file **9886805**, 3,095,204 bytes), by listing its
files and its classes' signatures only. No code was copied. Mod id **`vectorbots`** (name "VECTOR BOTS", author VECTOR,
licence `LicenseRef-Proprietary-EULA`), entry points `technologies.next.bots.VectorBots` and
`technologies.next.bots.client.VectorBotsClient`. Needs Fabric Loader 0.19+, Minecraft 26.3, Java 25, Fabric API; nothing
else. In the pack as `curse.maven:butterfingers-1674395:9886805` (`build.gradle`, after Combo Clash), and in the dev game.

### Ids (all `vectorbots:`)
- **Blocks** (each with an item): `sentry_turret`, `missile_battery`, `battery_mount`, `security_camera`,
  `surveillance_monitor`, `u` (the Camera Arm), `servo_arm`, `field_hand_dock` (Crop Bot Dock), `control_pod`,
  `control_pod_part`, `proximity_mine`, `station`, `relay_tower` (Signal Relay Tower).
- **Entities**: `spider_quad`, `spider_quad_mortar`, `nightjar`, `nightjar_mk2`, `cradle`, `cradle_vanguard`, `cradle_fa`,
  `cradle_h`, `field_hand` (shown as "Crop Bot"), `locomotive`, `train_car` (cargo, gun and tail cars are one type),
  `monorail`, `orbiting_dish`, `control_pod_seat`, and the shots `plasma_bolt`, `missile`, `autocannon_round`,
  `mortar_shell`. Also `exo/PlacedJacketEntity` (a jacket set down in the world; its id isn't in the lang file: unknown).
- **Items** (besides the block items): `spider_quad`, `spider_quad_mortar`, `nightjar`, `nightjar_mk2`, `cradle`,
  `cradle_vanguard`, `cradle_fa`, `cradle_h`, `field_hand`, `locomotive`, `cargo_car`, `gun_car`, `tail_car`,
  `monorail`, `orbiting_dish`, `terminal`, `longhammer`, `longhammer_drum`, `longknife`; the jacket set `combat_jacket`,
  `udf_helmet`, `udf_visor_helmet`, `exo_frame`, `shoulder_rig`, `jacket_cell`, `exo_rounds` (Ammo Belt), `exo_clip`,
  `exo_grenade` (Jacket Rocket); jacket upgrades `armor_plate_1..3`, `jump_jet_1..3`, `targeting_core_1..2`,
  `autocannon_kit`, `heavy_cannon_kit`, `heavy_cannon_kit_3`, `scatter_rifle_kit`, `marksman_rifle_kit`; machine kits
  `mine_layer_kit`, `forester_kit`, `mortar_kit`, `vanguard_kit`.
- **Damage types**: `vectorbots:autocannon` (in `#minecraft:bypasses_armor` and `#bypasses_cooldown`), `vectorbots:plasma_pulse`.
- **Tags it adds to**: `#minecraft:mineable/pickaxe` (its blocks), `#minecraft:can_breathe_under_water` (quads, Nightjars,
  Cradles). It defines **no tags of its own** for targets or friends.
- One creative tab, `itemGroup.vectorbots`. Rail items are added to it by `rail/Rail.addToGroup`.
- Not in the CurseForge page's list, new to us: the **Cradle** and **Cradle Vanguard** (two more mechs besides FA and H),
  the **Spider Quad Mortar**, the **Control Pod** (a seat that drives a machine from afar, with an artillery view), the
  **Terminal** (lists your machines), the **Proximity Mine**, the Cradle's **Longhammer** gun and **Longknife** blade, and the kits.

### Who the machines shoot
Every machine asks one public static method, **`SentryTurretBlockEntity.isFoe(LivingEntity)`**: the Sentry Turret, Missile
Battery, Spider Quad (and so the Nightjars, which are Spider Quads), Spider Quad Mortar, Cradle (`CradleEntity.isNpcFoe`),
the NPC Cradle driver, Proximity Mine, the Combat Jacket's AUTO aim (`ExoLogic`), every shot they fire, and the client's
targeting display. `isFriend` is "alive, not an armour stand, not a foe". There is **no owner, team or faction check**: a
player's turret and a survivor's turret shoot exactly the same things.

`isFoe(e)`, in order:
1. dead or dying: no. **A player: never** (so no machine ever shoots a player, trusted or not).
2. any `AbstractVillager` or `IronGolem`: never. A tamed `TamableAnimal`: never.
3. anything that is `Enemy` (every `Monster`): yes.
4. any other `Mob`: only while its target is a player, a villager, an iron golem, a tamed animal or a `vectorbots` entity.

What that means for the future, checked against our classes:
| Ours | Class | Shot by Butterfingers as it is |
|---|---|---|
| The dead (`FutureFerals`: zombies, husks) | `Monster` | **yes** |
| Androids (`FutureAndroid`) and war mechs (`FutureMech`) | `Monster` | **yes** |
| Frostborn Rigs (`FutureRig` extends `FutureMech`) | `Monster` | **yes** |
| Frostborn troopers with MCA and Kingdoms (`FutureTroopers`: MCA villagers) | `AbstractVillager` | **never**: patch 3 has to fix this |
| Frostborn troopers without MCA (`FutureTrooper`) | `PathfinderMob` | only while targeting a player or villager, not while fighting androids or the dead |
| Survivors and Omen pilots (MCA villagers, or plain villagers) | `AbstractVillager` | never (good) |
| Omens (`FutureOmen`) | `PathfinderMob` | only while targeting a player or villager |

So patch 3 has one hook to make: `isFoe` must say yes to `FutureTroopers.is(e)` and to `FutureTrooper`, and no to the
Omens. Since it's one static method, a mixin into it (`@Inject` at HEAD, cancellable) covers every machine at once. That
needs `compileOnly` on the jar, or a `@Pseudo` mixin by name. It is a mixin into a closed-source mod: changing its
behaviour at run time, not copying it, but worth Andy's OK before patch 3. If he'd rather not, the only other lever is
what our mobs are, and turning troopers into `Monster`s isn't possible for MCA villagers.

**Who hunts the machines back** (`mixin/MobEntityMixin`): every `Enemy` mob that already has a
`NearestAttackableTargetGoal` for **iron golems** gets two more: Spider Quads (spiders only in the dark), and Cradles that
have someone in them (`MannedCradleTargetGoal`). Zombies and husks have that goal, so the dead go for them. **Our androids,
war mechs and Rigs don't** (their goals name players, zombies, Omens and troopers), so patch 3 has to add Spider Quads
and crewed Cradles to their targets itself, and to the troopers'.

### NPCs and the machines
- **Cradles take NPC pilots.** `CradleEntity.npcMayRide`: any `Mob` that isn't `Enemy` or a Cradle, at most 1 block wide
  and 2.4 tall. Villagers and MCA villagers fit. A crewed Cradle is driven by `NpcDrive`: it looks for foes within 40
  blocks, fires within 36, stays within 56 of its post (the pilot's `Mob` home if it has one) and patrols back to it.
  Which Cradles have a built-in gun and which need a Longhammer or Longknife mounted is unknown (`builtInGun`, `hasGun`).
- **`CradleDocks`** (says `VERSION = 1`; public static methods, so plainly meant for other code): `board(npc, cradle)`,
  `crew(cradle)`, `disembark`, `setDock` / `dock` / `clearDock`, `post(cradle, pos, radius)`, `sendHome`, `home`,
  `threat(cradle, radius)`, `free`, `docked(level, pos, radius)`. Players assign crews with the Terminal. **This is how
  patch 5 puts survivors in Cradles.**
- **Nightjars aren't ridden.** `NightjarEntity` and `NightjarMk2Entity` extend `SpiderQuadEntity`: walking guns with the
  quad's follow / guard / stay modes (`getMode`), not mechs with a seat. The plan's "mechs you ride: Night Jar" is wrong
  for this build; the riders are the four Cradles.
- **Spider Quads and Nightjars** have an owner, set only from a `Player` (`setOwner(Player)`). An unowned one is
  possible in code; how it behaves unowned (does it guard where it stands?) is unknown until tried in game.
- **The Combat Jacket on an NPC: yes.** `exo/ExoApi` (says `VERSION = 2`): `dress(entity, …)` puts the jacket and helmet on
  any `LivingEntity`, `wearing`, `rigged`, `raise`, `fired`, `firedRifle`, `cannonStats`, `rifleStats`,
  `cannonMuzzle`, `dodge`, `fit(entity, module)`, `modules`. Whether a dressed NPC fires by itself, or our code has to
  call `fired` / `firedRifle` when it shoots, is unknown: patch 5 tries it.
- **The train**: `LocomotiveEntity` is a vanilla `Minecart`. The Locomotive and Monorail items go on any block in
  `#minecraft:rails` (plain vanilla rail); cars are added behind it (`addCar`). It stops at a **Station** block. Any
  entity can ride while there are seats (no player check). Owner set from the placing player.
- **Relays**: Signal Relay Towers (48-block reach) and Orbiting Dishes extend how far the Control Pod and Terminal reach
  (up to 256) and allow artillery strikes (4 shells, 30 s cooldown).

### Recipes
59 recipes in `data/vectorbots/recipe/`, all vanilla crafting (shaped or shapeless), one per item except
`combat_jacket_rigged`, `jacket_cell_recharge` and `udf_helmet_from_visor`. File names match item ids. Example: the Sentry
Turret is crossbow, iron ingots, a redstone block and smooth stone. For patch 6 the faction-only ones are `cradle`,
`cradle_vanguard`, `cradle_fa`, `cradle_h`, `nightjar`, `nightjar_mk2`, `locomotive`, `cargo_car`, `gun_car`,
`tail_car`, `monorail`, `station`, `relay_tower`, `orbiting_dish`, and the jacket set (`combat_jacket`,
`combat_jacket_rigged`, `udf_helmet`, `udf_visor_helmet`, `udf_helmet_from_visor`, `exo_frame`, `shoulder_rig`,
`jacket_cell`, `jacket_cell_recharge`, `exo_rounds`, `exo_clip`, `exo_grenade`). Open questions for Andy: the jacket
upgrades and gun kits, the Longhammer and Longknife, the Control Pod, Terminal, Spider Quad Mortar, Proximity Mine and
the machine kits are in neither list.

### Config
- Server: `config/vectorbots-exo.json`, with `drainPlayers` and `mineHitsPlayers` (whether jacket shots drain players and
  whether mines hurt players). No other server config and no gamerules seen.
- Client: `vector-bots-hud.json` (targeting display) and `vector-holo.json` (HUD colours).

### Other
- Mixins: server ones into `Mob` (the hunting goals above), `ServerLevel` and `PlayerList` (sound and packets for remote
  viewers); client ones into the camera, player model, HUD, input and lighting. A clash with our own client mixins
  (camera, first-person hands, player model) is possible and only shows in game.
- It carries a `vectoritems` alias (`LegacyVectorItemsAlias`): worlds from the older "VECTOR ITEMS" mod are moved onto
  `vectorbots` ids. Its `fabric.mod.json` says it will later declare it breaks `vectoritems` below 1.2.0. We have neither.
- No events or entrypoints for other mods besides the public static methods above.
- Unknown until played: whether its client mixins clash with ours, how unowned quads behave, which Cradles fire without a
  mounted gun, and whether a dressed NPC uses the jacket's guns.
