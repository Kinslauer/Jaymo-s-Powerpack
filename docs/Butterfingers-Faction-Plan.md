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
- **Wary until you earn it**: design how a traveller earns their trust, through `new-gameplay`, and ask Andy before
  building it (see Open questions). Until then they don't attack you, but won't trade with you or let you into a holdout.
- Holdouts: where they are in `LosPerrito` and `FutureCities`, and what one looks like. Plan this with Andy.
- **Done when**: survivors appear in holdouts, fight all three enemies, and their trust works as Andy agreed.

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
- Holdouts get Sentry Turrets, Missile Batteries on their high ground, Spider Quads on guard, and Cameras with a
  Monitor inside. They're set up on the survivors' side.
- **Done when**: a holdout comes with its defences, and they fight the attackers.

### Patch 5: mechs, rail and the jacket (after 2 and 3)
**Owns**: new `FutureSurvivorMachines` in `power/chrono/future`.
- Survivors pilot CRADLE-FA, CRADLE-H and Night Jar / Mk2 mechs, and some wear the Combat Jacket. If patch 1 found NPCs
  can't ride them, work out the nearest thing with Andy (for example parked mechs a survivor climbs into when attacked).
- The armoured train and the monorail run between holdouts. Players may ride them once the survivors trust them, but
  can't build them.
- **Done when**: these turn up with the survivors and fight on their side.

### Patch 6: what players can build (after patch 1)
**Owns**: recipe data overrides for Butterfingers (`src/main/resources/data/<its namespace>/recipe/`), and nothing else.
- Players can build the Sentry Turret, Missile Battery, Spider Quad, Cameras and Monitor, Servo Arm and Field Hand.
- Switch off the recipes for the CRADLEs, Night Jars, train, monorail and its parts, and the Combat Jacket set, so only
  the faction has them. Hide them in JEI too.
- Fit the remaining recipes to our materials and gear rules (`docs/Gear-Audit-Plan.md`), if Andy wants that (Open
  questions).
- **Done when**: JEI shows only the player-buildable machines, and the faction-only ones can't be made.

## Open questions for Andy
1. How does a traveller earn the survivors' trust: quests, trade, helping a holdout fight off an attack, or something
   else? What changes once they trust you?
2. Where are the holdouts, and how many? Fortified buildings in the city, the east bridge (the last stand), rooftops?
3. Can players build their machines in the present day, or only in the future (as with modern guns)?
4. Do the player recipes stay as Butterfingers made them, or move to our materials and the forge?
5. Once trusted, can a player ride or borrow a survivor mech, or only the train?

## What the jar says
(Patch 1 fills this in.)
