---
type: picklist
source: TownTopia 0.1.5 (towntopia-0.1.5.jar) + Immersive Armors 1.8.3+26.3
url: https://town-topia.com/wiki · https://www.curseforge.com/minecraft/mc-mods/immersive-armors
licence: TownTopia License (All Rights Reserved, Heragoga & UrEasyKill76) · verdict: ideas only · Immersive Armors (GPL-3.0-only, Conczin / Luke100000) · verdict: install (Fabric 26.3) or cherry-pick
status: picked
created: 2026-12-06
tags: [inbox, picklist, kingdoms, villagers, buildings, armour]
picked: 2026-12-06
---

# TownTopia & Immersive Armors pick-list

Two mods, two verdicts up front:
- **TownTopia 0.1.5** is NeoForge 1.21.1 (with GeckoLib) and **All Rights Reserved** — **ideas only.** None of its code, models, animations, textures, sounds or text can be copied or run on our 26.3 Fabric pack. Every TownTopia row below is an original Kingdoms rebuild of buildings, mob interactions and villager actions we don't already have (what we already have is listed under *Already ours* at the bottom).
- **Immersive Armors** (`1.8.3+26.3`, Conczin / Luke100000) **has a native Fabric 26.3 build** (only requires Fabric API; optional Cloth Config) and is **GPL-3.0-only**. We can install it directly (with a preset/compat pass for our pack rules and factions) or cherry-pick individual sets.

## Questions

### How do you want Immersive Armors in the pack? ^ia-mode
**Andy's answer:** Install 1.8.3+26.3 with a preset & Kingdoms compat pass ^ia-install (note: steam punk guards should wear various parts of the set.)
It ships a native Fabric 26.3 jar (`1.8.3+26.3`, GPL-3.0-only), so we don't have to remake it unless you only want a couple of sets.
- (*) **Install 1.8.3+26.3 with a preset & Kingdoms compat pass** ^ia-install
  Ship the mod directly, tune recipes/durability/toggles to match our pack rules (`ArmourWear`, Knowledge tiers, theme), and optionally assign sets to factions.
- ( ) **Install 1.8.3+26.3 as-is, no cuts** ^ia-raw
  Drop the Fabric 26.3 jar straight into the pack with all 10 sets and default settings.
- ( ) **Don't install the jar — only rebuild the sets I tick below** ^ia-cherry-pick
  Keep the mod out and recreate only the ticked sets on our own `Armory` / `HeraldryArmour` classes.

### How should any new buildings be placed in towns? ^placement
**Andy's answer:** Kingdoms' own builder crews and Mason's Table ^builder-crew (note: use our existing method of designation)
TownTopia registers player-built rooms by hanging a building token in an item frame by the door, while Kingdoms raises buildings with builder crews and plots.
- (*) **Kingdoms' own builder crews and Mason's Table** ^builder-crew
  New buildings join `Buildings` / `JobHalls` so towns raise them as they grow, and players can place them through `MasonTable` / `Areas` plots.
- ( ) **Room tokens in item frames (TekTopia / TownTopia style)** ^tokens
  Players build any room themselves and hang a token in an item frame by its door to register it as a School, Library, Ranch, etc.
- ( ) **Both: towns grow them, and players can designate custom rooms** ^both
  Settlements build them on their own, and a player can also mark a custom-built room for a town job.

### Where should villager diaries and stock orders live? ^ui-home
**Andy's answer:** Inside our existing town and villager UIs ^existing-ui
If you pick the diary or stock-order rows below, we can fold them into our existing town UIs or give them dedicated tabs.
- (*) **Inside our existing town and villager UIs** ^existing-ui
  Diary entries show under villager talk / `TownDoings`, and stock minimums sit on `TownLedger` / storehouse interaction — no extra books or clutter.
- ( ) **Dedicated Diary and Stock screens** ^dedicated-ui
  A Diary button on each villager's screen and a Stock tab when opening the town storehouse.

## Buildings we don't have

- [x] **Village Schoolhouse** `L` ^tt-school
  A town school with desks, chairs and a Teacher who runs daytime lessons for village children in reading, farming, smithing, archery, healing, cooking and more. Children who finish school grow up with a favourite trade and a head start instead of only knowing the basics.
  For us: a new building in `Buildings` / `JobHalls` (distinct from `SchoolHalls`, which is for Weapon Forms fighting schools), with a teacher role and child lesson schedule on our MCA villagers.
  Notes: find a template before building anything

- [x] **Archery Range** `M` ^tt-archery-range
  An outdoor shooting yard with target lanes where town archers actually step up, draw, loose arrows at targets and walk downrange to recover their arrows.
  For us: a new military building beside `Buildings::barracks` and `JobHalls::trainingHall`, tied into `WallArchers` and town archer guards.
  Notes:

- [x] **Town Library (reading hall)** `M` ^tt-library
  A dedicated library hall with shelves, tables and lecterns where grown villagers spend free time sitting and reading books to improve their trade skill and intelligence.
  For us: a real town building in `Buildings` (distinct from `Library.java`, which is our masons' pattern-book catalogue), wired into `Research` and villager leisure AI.
  Notes:

- [x] **Mage Tower** `M` ^tt-mage-tower
  A wizard's tower where a town mage studies, stores reagents and steps out to cast protective or utility magic for the settlement.
  For us: a new building in `Buildings` for `CourtWizards` and town mages, tying into `Spellcraft` and `WizardTrials`.
  Notes:

- [x] **Ranch & Livestock Yard** `M` ^tt-ranch
  A proper ranch building with fenced pens, gates and feed storage, worked by a dedicated Rancher who breeds livestock in turns, milks cows, shears sheep and keeps the herd healthy.
  For us: upgrades our basic `Buildings::pen` into a full job hall with a Rancher role alongside `Slaughter` and `Farmers`.
  Notes:

## Daily life & social mob interactions

- [x] **Evening routines & visiting neighbours** `M` ^tt-evening-routine
  When work ends, each villager picks an evening plan instead of just wandering or rushing to bed: a quiet night at home, heading to the tavern, sitting by a campfire, or walking over to visit a neighbour's house.
  For us: an evening schedule layer on MCA villagers that links homes, `Buildings::tavern` and town campfires, complementing `Overheard` scenes.
  Notes:

- [x] **Tavern pair dancing & village band** `M` ^tt-tavern-dance
  Villagers pair up and dance together in the tavern when music plays, and multiple village musicians can play together on different instruments (lute, flute, drum, fiddle) as a band.
  For us: extends `Bards` (currently one lute player) with multi-instrument tavern bands (like `GoblinBands` does for goblins) and paired villager dance animations.
  Notes:

- [x] **Town campfire gatherings** `S` ^tt-town-campfire
  Villagers with free time gather around any lit campfire in town to warm their hands, chat and cheer up.
  For us: brings our barbarian `Firesides` poses and idle interactions to regular townsfolk around town campfires (alongside `CampfireWard`).
  Notes:

- [x] **Children's school day, homework & play** `M` ^tt-child-life
  Village kids attend daytime lessons at the schoolhouse, play together outdoors in free time, and stay home doing quiet homework before bed.
  For us: a child routine on MCA children tied to the Village Schoolhouse (or home homework if no school stands yet), feeding into their adult trade when they grow up.
  Notes:

- [x] **Villager thought bubbles & visible moods** `M` ^tt-thought-bubbles
  Small icon bubbles pop above villagers' heads showing what they want or feel right now (hungry, missing a tool, chatting, sleepy, frightened, happy).
  For us: a lightweight billboard icon renderer on MCA villagers and `Workers` — matches your standing ruling for speech bubbles over chat spam.
  Notes:

- [x] **Villager personal diary** `M` ^tt-villager-diary
  Each villager keeps a short day-by-day diary of what they worked on, who they talked to, what they ate, and big town news (births, raids, new buildings, visiting merchants).
  For us: a compact per-villager log fed by `TownWork`, `Overheard` and town events, readable when you inspect or talk to them.
  Notes: or loot it from their home or corpse.

- [x] **Food variety & meal fatigue** `S` ^tt-food-variety
  Villagers notice if they eat the same food day after day ("The same food again...") and get a mood and work-speed lift when the cookhouse serves varied meals.
  For us: tracks recent meals on `TownHunger` / `Meals` and rewards towns whose cookhouse stocks multiple dishes (and Kitchen foods when loaded).
  Notes:

- [x] **Travelers camping overnight & tavern guest beds** `M` ^tt-traveler-camp
  Merchants and travelers who arrive late stay the night — taking spare guest beds in the tavern, or pitching a small traveler's campfire on the edge of town until morning. Breaking their campfire sends them off upset and keeps visitors away the next day.
  For us: extends `Visitors` (who currently leave at dusk) with overnight tavern stays and an outskirts traveler campfire event.
  Notes:

## Worker & town actions

- [x] **Farmers getting muddy & washing at cauldrons** `M` ^tt-farmer-wash
  Working the fields gets a farmer visibly dirty over the day; before or after their shift they walk to a water cauldron to wash up, turning the cauldron water muddy until it's refilled with a bucket.
  For us: a dirt-stage overlay and cauldron-washing action on `Farmers` / `WorkScenes` (with bucket refills from town water).
  Notes:

- [x] **Leading stray animals back on a real lead** `M` ^tt-lead-strays
  When livestock wander out of a pen or a butcher fetches an animal, the villager attaches a real lead and walks it back through the gate instead of leaving it loose or only slaughtering on the spot.
  For us: adds lead-walking and gate-herding to `Slaughter` and the Rancher role (respecting our standing rule that animals inside houses/shops still get shooed).
  Notes:

- [x] **Archers practicing at lanes & picking up arrows** `S` ^tt-archer-practice
  Off-duty archers head to the archery range, shoot volleys at targets to sharpen their aim, and walk downrange to recover spent arrows.
  For us: an off-duty routine on `WallArchers` and town archers when an Archery Range is built.
  Notes:

- [x] **Barracks squad drills & day/night watch shifts** `M` ^tt-guard-drills
  Guards run scheduled formation drills together at the barracks under a captain and split into day-watch and night-watch shifts so someone is always awake on patrol.
  For us: extends `GuardDrills` (currently veteran-vs-player sparring) to guard-to-guard barracks drills and explicit day/night guard rosters.
  Notes:

- [x] **Cleric daily rounds & shelter care** `S` ^tt-cleric-rounds
  Between fights, the town healer walks rounds checking on bruised villagers and tends frightened townsfolk sheltering indoors during or after a raid.
  For us: expands `ClericHeals` (currently combat splashes) and `TownTrades` healers with peaceful rounds and post-raid care.
  Notes:

- [x] **Druid & Miner handoff (regrowing mines & saplings)** `M` ^tt-druid-handoff
  A town druid replants saplings around the woodcutter's clearing and steps into a dug-out mine shaft to slowly regrow stone and ore veins while the miner waits — a living loop between two town jobs.
  For us: ties a town druid NPC into `Mines` / `ShaftMiners` and our woodcutters (`Workers`), fitting the pack's nature/feedback-loop design.
  Notes:

- [x] **Town Mage lighting dark corners at dusk** `S` ^tt-mage-lights
  At dusk a town mage walks the streets placing temporary magical lights in dark spots around the settlement, and practices casting by their tower during the day.
  For us: an evening patrol action for `CourtWizards` / town mages using our existing mana-light FX (`Lore.md` motes/orbs).
  Notes:

- [x] **Enchanter trance & custom book orders** `M` ^tt-enchanter-orders
  A town enchanter enters a visible glowing trance at the enchanting table to fulfill book orders from the town or player, fetching books and lapis from storage first.
  For us: an enchanting work scene in `WorkScenes` + order queue tied to `TownWork` and `Storage` (respecting our Knowledge Level 3 enchanting unlock).
  Notes:

- [x] **Blacksmith gear recycling at the forge** `S` ^tt-smith-recycle
  Beyond forging and mending, the town smith melts down worn-out or surplus iron/bronze tools and armour back into ingots at the forge.
  For us: adds a recycling pass to `WorkScenes` and `SmithMending` using real items in `Storage`.
  Notes:

- [x] **Town storage stock orders ("always keep 16 bread")** `M` ^tt-stock-orders
  Set standing stock minimums on the town storehouse (e.g. always keep 16 bread, 4 iron axes) so the cook, smith and workers prioritize refilling what's short.
  For us: a target-stock list on `Storage` / `Storehouse` that guides `TownWork` batch priorities.
  Notes:

- [x] **Workers fetching real tools & supplies from storage** `M` ^tt-fetch-supplies
  When a worker's hoe, axe, pickaxe, bucket or quiver runs out, they physically walk to the storehouse to grab a replacement — and visibly pause with a thought bubble if the town is out.
  For us: hooks `Workers` and `TownWork` into `Storage` tool withdrawals, giving players a clear reason to keep the smith and storehouse supplied.
  Notes:

- [x] **Lookout bell runner & coordinated sheltering** `S` ^tt-bell-runner
  When hostiles are spotted, the nearest guard or lookout sprints to physically ring the town bell while non-combatants rush indoors and guards rally to the threat.
  For us: builds on `AlarmBells` and `McaShelterMixin` so the bell is visibly run to and rung by a town lookout instead of only by a player or passive trigger.
  Notes:

- [x] **Kidnapper raid twist (carrying off a villager)** `M` ^tt-kidnap-raid
  One kind of raid tries to grab a villager and carry them away rather than only fighting in the square, creating a live rescue chase for players and guards.
  For us: a new raid behaviour riding on our existing downed/carry/captive mechanics (`CaptivePose`, `Bearers`, `Shelter`) and town raids.
  Notes:

## Immersive Armors (1.8.3+26.3 · Fabric 26.3 · GPL-3.0)

- [x] **Install Immersive Armors 1.8.3+26.3 in the pack** `S` ^ia-install-all
  Adds Conczin's Fabric 26.3 jar directly (requires Fabric API only), bringing its 3D custom-modeled armor sets and passive traits into the modpack.
  For us: add `1.8.3+26.3` to the pack and wire a preset class (like `FantasyArmorPreset`) if any pieces need disabling or tuning.
  Notes:

- [x] **Wire sets into Kingdoms factions, guards & smithing** `M` ^ia-factions
  Put the armor sets onto fitting factions and shops instead of leaving them as plain crafting-table gear (e.g. Warrior/Bone on barbarian camps, Prismarine on Tideborn, Steampunk in `SteamTowns`, Divine on Faith-creed realms), and align durability with `ArmourWear`.
  For us: a compat/preset pass modeled on `FantasyArmorCompat` and `HeraldryWear`, plus `ArmourForging` / Knowledge-tier gating if wanted.
  Notes:

- [x] **Wooden Armor** `S` ^ia-wooden
  Primitive early-game timber plates offering solid arrow and explosion protection.
  For us: fits early-tier survival before iron (`LightArmour` / Knowledge Lv0), or kept enabled in the Immersive Armors config.
  Notes:

- [x] **Bone Armor (Skeleton)** `S` ^ia-bone
  Lightweight bone plates that boost movement speed slightly, deter skeleton aggression and hurt melee attackers.
  For us: fits wild hunters, raiders or necromancy-adjacent loot; kept enabled or tuned in config.
  Notes:

- [x] **Wither Armor** `S` ^ia-wither
  Dark upgraded bone set: regular skeletons ignore you, and nearby/melee foes take Wither damage.
  For us: high-tier dark/Nether or undead-hunter set; kept enabled or gated by Knowledge tier.
  Notes: wither damage on every 3rd hit

- [x] **Warrior (Viking) Armor** `S` ^ia-warrior
  Furred Viking-style melee set that boosts axe damage and grants a Berserk bonus as your health drops.
  For us: natural fit for northern realms, barbarian camps (`CampBuildings`) and Brute/Axe-form fighters.
  Notes:

- [x] **Heavy Armor** `S` ^ia-heavy
  Maximum protection and heavy knockback resistance in exchange for slower movement.
  For us: pairs cleanly with `ArmourWear` and `HeraldryArmour` heavy plate roles (and `WindArmor` weight rules).
  Notes:

- [x] **Robe Armor** `S` ^ia-robe
  Fluffy dyeable wool robes with fire resistance and fire-damage retaliation.
  For us: complements `SorcererRobes` and Emberborn/caster play; dyeable cloth fits our tailor/wardrobe style.
  Notes:

- [ ] **Slime Armor** `S` ^ia-slime
  Bouncy armor that knocks melee attackers backward and dampens explosion damage.
  For us: quirky utility set (toggleable off in config if it feels too silly for the medieval tone).
  Notes:

- [x] **Divine Armor** `S` ^ia-divine
  Gold-and-red set with dyeable cloth that completely negates one incoming attack every minute.
  For us: fits Faith-creed realms, patron champions or Divine-born; note our standing rule that vanilla gold gear is off, so this would be treated as ceremonial/blessed gear or tuned.
  Notes:

- [x] **Prismarine Armor** `S` ^ia-prismarine
  Aquatic ocean-material armor styled for underwater play.
  For us: natural match for Tideborn havens (`TidalTowns`) and sea exploration.
  Notes:

- [x] **Steampunk Armor & HUD** `M` ^ia-steampunk
  Brass clockwork armor with a custom HUD overlay and mechanical traits.
  For us: fits `SteamTowns` and the Tinkerer — note Andy's medieval-theme filter (`Wardrobe`) if you'd rather disable it or lock it to Steam Towns only.
  Notes:

## Notes

## Already ours

These TownTopia features are already covered in Jaymo's Kingdoms, so they aren't listed as new rows above:
- **Core buildings**: Town Hall / seat (`Castle`, `Buildings`), Houses, Barracks (`Buildings::barracks`), Guard Towers & Watchtowers (`Buildings::tower`, `TownProjects`, `WallArchers`), Smithy (`Buildings::smithy`), Cookhouse (`Buildings::cookhouse`), Butchery (`JobHalls::butcher`), Tavern (`Buildings::tavern`, `DntBuildings`), Market Stalls (`Buildings::stall`, `ShopStalls`), Storehouse (`Storehouse`, `Storage`), Mines (`Mines`, `MinePit`, `DntMine`, `ShaftMiners`), Infirmary (`JobHalls::infirmary`).
- **Visible trade work & real economy**: Smiths heating/hammering/quenching and cooks prepping/cooking (`WorkScenes`), butchers slaughtering livestock and bringing meat back (`Slaughter`), real goods in/out of storage (`TownWork`, `Production`), smiths mending guard gear (`SmithMending`), town anglers fighting fish (`Anglers`), builder crews and player schematic building (`Builders`, `MasonTable`).
- **Town life, defence & visitors**: Tavern lute bard (`Bards`), barbarian campfire life (`Firesides`), villager-to-villager overheard scenes (`Overheard`), alarm bells (`AlarmBells`), combat cleric healing splashes (`ClericHeals`), daytime visiting villagers (`Visitors`), veteran-vs-player guard sparring (`GuardDrills`), town status page and ledger (`TownDoings`, `TownLedger`).
