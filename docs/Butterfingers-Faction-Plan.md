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

### Patch 1: add the mod and read the jar (do this first)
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

### Patch 2: the survivors as people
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

### Patch 3: who the machines shoot (after patch 1)
**Owns**: a new `compat/ButterfingersCompat` (by reflection, or a soft dependency, the way `SpellEngineCompat` is done),
plus any tags or mixins it needs.
- Make Butterfingers machines treat the future's dead, the Frostborn troopers and the androids as hostile, and the
  survivors, the pilots, the Omens and their owner as friendly. Use whatever patch 1 found it targets by.
- The pack has to work without the mod: nothing crashes or fails to load if Butterfingers is missing.
- **Done when**: a turret placed in the future shoots the three enemies and holds fire on survivors (written as a check
  in game for Andy, since dev runs only happen when he asks).

### Patch 4: holdout defences (after 2 and 3)
**Owns**: the holdout building code from patch 2 (the part that places machines), and nothing else.
- Holdout encampments get Sentry Turrets, Missile Batteries on their high ground, Spider Quads on guard, Cameras with a
  Monitor inside, Servo Arms at the stores, and Field Hands working the farms. They're set up on the survivors' side.
- **Done when**: a holdout comes with its defences, and they fight the attackers.

### Patch 5: mechs, rail and the jacket (after 2 and 3)
**Owns**: new `FutureSurvivorMachines` in `power/chrono/future`.
- Survivors pilot CRADLE-FA, CRADLE-H and Night Jar / Mk2 mechs, and some wear the Combat Jacket. If patch 1 found NPCs
  can't ride them, work out the nearest thing with Andy (for example parked mechs a survivor climbs into when attacked).
- The armoured train and the monorail run between holdouts. Players may ride them once the survivors trust them.
- **Trade**: once trusted, survivors trade mechs and future tech (the faction-only machines too, the Combat Jacket, and
  future gear such as `FutureGuns`). Plan the trade list and prices with Andy through `new-gameplay`; the MCA villager
  route the pilots use may already offer a way to trade.
- **Done when**: these turn up with the survivors and fight on their side, and a trusted player can buy them.

### Patch 6: future only, and what players can build (after patch 1)
**Owns**: recipe data overrides for Butterfingers (`src/main/resources/data/<its namespace>/recipe/`), and a new
`compat/ButterfingersFuture` for the future-only rule. Don't edit `ButterfingersCompat` (patch 3's).
- **Future only.** Outside the future, no Butterfingers machine can be crafted, and none show in creative tabs or JEI.
  `armory/TaczGuns` does this for modern guns and is the example to follow. One a Chrono brings back from the future
  still places and works in the present.
- Players can build the Sentry Turret, Missile Battery, Spider Quad, Cameras and Monitor, Servo Arm and Field Hand, in the
  future, with Butterfingers' own recipes unchanged.
- Switch off the recipes for the CRADLEs, Night Jars, train, monorail and its parts, and the Combat Jacket set. Players
  get these only by trading with the survivors (patch 5).
- **Done when**: in the future JEI shows only the player-buildable machines; outside it, none at all; and the
  faction-only ones can't be crafted anywhere.

## Open questions for Andy
All five answered (see "Andy's picks"). Write new ones here as they come up.

## What the jar says
(Patch 1 fills this in.)
