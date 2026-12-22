---
type: picklist
source: KenshiCraft 0.6.1j (kenshicraft-0.6.1j-curseforge.jar, by M3098)
url: https://www.curseforge.com/minecraft/mc-mods/kenshicraft · https://kenshicraft.ru
licence: All Rights Reserved (redistribution allowed with credit to M3098; META-INF/NOTICE-AUTHOR.txt forbids decompiling or cloning from the jar) · verdict: ideas only
status: picked
created: 2026-12-21
tags: [inbox, picklist, kenshicraft, kingdoms, npcs]
picked: 2026-12-21
---

# KenshiCraft & NPC interactions pick-list

Verdict up front: **we cannot port `kenshicraft-0.6.1j-curseforge.jar` to Fabric 26.3.** First, it is **All Rights Reserved** by **M3098** (`https://kenshicraft.ru`), allowing only unmodified modpack redistribution with credit, and `META-INF/NOTICE-AUTHOR.txt` inside the archive explicitly forbids decompiling, modifying, or reproducing its code, assets or features from decompiled output (so no code or assets from the jar were decompiled or copied; for an official port or licence permission, contact M3098 at https://kenshicraft.ru). Second, it is a **Forge 1.20.1 total conversion** (3,643 classes bundling native Jolt JNI physics and ImGui) built around a fixed 68-zone Kenshi continent, its own non-MCA humanoids, and its own sky/LOD/limb/ragdoll stack that would collide directly with Kingdoms, MCA, Powers `Wounds`/`Downed`, Kitchen ragdolls, and Iris.

Good news: **most of its core survival loop is already in our 26.3 pack** (limb health, bleeding, knockouts, dismemberment, wooden/iron/Rig prosthetics, brass implants, carrying bodies, ragdolls, bounties, guard arrests, bag searches, hails, prejudice, captivity, tavern drifters, and hired companies — listed under *Already ours* at the bottom). Every row below is a **clean-room original 26.3 feature** inspired by public sandbox-RPG descriptions and built on our own MCA villagers, Kingdoms factions, and `Lore.md` canon. Kenshi's fixed 68-zone map, Kenshi-IP races/factions, and custom sky/LOD engines are left out on purpose so our Overworld, lore and shaders stay intact.

## Questions

### How do you want to handle KenshiCraft's All Rights Reserved licence? ^kc-mode
**Andy's answer:** Build only original 26.3 NPC & sandbox ideas ticked below on our own Kingdoms / Powers classes ^kc-clean
`kenshicraft-0.6.1j-curseforge.jar` is Forge 1.20.1 and All Rights Reserved by M3098 (`https://kenshicraft.ru`), with an explicit author notice against decompiling or cloning from the jar.
- (*) **Build only original 26.3 NPC & sandbox ideas ticked below on our own Kingdoms / Powers classes** ^kc-clean
  Zero code, models, textures or text from KenshiCraft; everything is written from scratch on MCA villagers, `Approaches`, `Hails`, `Bounties`, `Captives` and `Company`, placed in `Lore.md`.
- ( ) **Hold off — I will reach out to M3098 (kenshicraft.ru) about written permission first** ^kc-permission
  Do not build clean-room alternatives yet while you contact the author.

### How should road, gate & patrol confrontations play out? ^kc-talk-flow
**Andy's answer:** In-world hail bubbles & wheel first (`AskHails`), opening full talk only if you parley ^kc-hail-first
Kingdoms supports both live in-world speech-bubble choices (`AskHails` / `HailsClient`) and close-up letterbox talks (`DialogueCinematic` / `TalkScreen`).
- (*) **In-world hail bubbles & wheel first (`AskHails`), opening full talk only if you parley** ^kc-hail-first
  Bandits, gate guards and patrols call out over their heads as they step up so you can toss coin, bluff, or draw steel on the move without locking your camera in a dangerous spot.
- ( ) **Close-up letterbox talk (`DialogueCinematic` / `TalkScreen`) whenever an NPC halts you** ^kc-cinematic
  Stops both speakers face-to-face (with cutscene invulnerability per your standing ruling) until you pick an answer or break off.

### Where should harsher wasteland-style encounters (mancatchers, zealot patrols, strict gate checks) happen? ^kc-harshness
**Andy's answer:** Only in fitting realms & wild borders (Purist / Tyrant / Faith realms, outlaw roads, camp borders) ^kc-regional
Friendly Heartlander villages feel very different from Purist kingdoms, Faith-creed borders and outlaw roads.
- (*) **Only in fitting realms & wild borders (Purist / Tyrant / Faith realms, outlaw roads, camp borders)** ^kc-regional
  Keeps ordinary friendly villages welcoming while making authoritarian realms, camp borders and lawless roads feel dangerous and distinct.
- ( ) **Across the whole Overworld, scaled by local law and your reputation** ^kc-everywhere
  Every walled town runs gate pat-downs and bounty sweeps, and mancatchers prowl any unpatrolled road.

## NPC interactions (original Kingdoms & MCA builds)

### Road, gate & law confrontations

- [x] **Road bandit shakedowns & starving-raider demands** `M` ^kc-highway-shakedown
  Instead of attacking silently on sight, road bandits and hungry camp stragglers who outnumber a traveller step out to hail you first: toss coin or rations to pass peacefully, intimidate them into backing off if your gear, Valor or deed titles are fierce, or refuse and fight.
  For us: a pre-combat parley layer on `BanditCamps` and `Bandits` using `AskHails`, `Hails` tension, `GearTalk` and `DeedTitles` (keeping masked outlaws unnamed per `Outlaws`).
  Notes:

- [x] **Gatehouse checkpoints, contraband pat-downs & corrupt bribes** `M` ^kc-gate-check
  Guards posted at a walled town's or haven's gate physically step forward to halt outsiders arriving masked, weapon-drawn, carrying contraband, or hauling a body over their shoulder — ordering you to unmask, submit to a quick pocket check, explain who you're carrying, or slip a bribe to a greedy guard (Coin or corrupt realms) to look the other way.
  For us: ties `HavenGates` and walled-town gates into `Approaches` bag searches, `MaskedFaces`, `Smuggling`, `StolenGoods` and Powers `Carry` / `Bounties`.
  Notes:

- [x] **Purist & zealot patrol confrontations on the road** `M` ^kc-purist-patrols
  In `Purists` realms or militant Faith-creed lands, roving patrols stop non-human bloods, visible brass implants/Rig limbs, or unmasked sorcerers on the highway — demanding to see a realm safe-conduct pass, hear a creed commandment, or confirm a local human companion is vouching for them, escalating to an `Arrests` attempt rather than instant slaughter if defied.
  For us: connects `Purists`, `Prejudice`, `RealmFaiths`, `FaithMutters`, Powers `Implants` / `RigLimbs`, and `Arrests` into a talk-first road patrol encounter.
  Notes:

- [x] **Roving bounty hunters tracking & carrying in wanted players** `M` ^kc-bounty-hunters
  Let your bounty climb high enough in a nearby realm and armed MCA bounty hunters track your rough last-seen area, hail you with one chance to come quietly in irons or buy a day's head start, and — if they knock you `Downed` — physically hoist you onto a shoulder (`Carry`) and march you toward the realm's ruler or jail instead of leaving you dead on the road.
  For us: mirrors `Bounties` onto NPC hunters using Powers `Downed`, `Carry` and Kingdoms `Arrests` (no teleporting, matching your realistic-captivity ruling).
  Notes:

- [x] **Opportunist mancatchers & live road-capture marches** `L` ^kc-mancatchers
  Near hostile barbarian, orc or pirate borders, prowling mancatcher bands watch aftermath sites for `Downed` survivors (bandits, travellers, or careless players), patch bleeding cuts just enough to keep the prize alive, clap a breakable rope/collar on them, and march them overland toward camp — giving you or your companions a window to bribe, pick, cut free, or ambush the column before reaching the stakes.
  For us: links Powers `Downed` with Kingdoms `CaptiveCare`, `CaptiveLeads`, `Captures` and `Captives` as a live overland capture march rather than only a post-death fade.
  Notes:

### Taverns, drifters & companions

- [x] **Unique tavern specialists with stories & signing conditions** `M` ^kc-unique-drifters
  Alongside ordinary coin-hired drifters, taverns occasionally seat a named specialist (a disgraced veteran guard, a fugitive field surgeon, a scarred road scout, an indebted smith's apprentice) who won't sign on for plain coin — sit with them to hear their story and settle a debt, grudge, or sparring test to recruit them into your `Company`.
  For us: authored recruit encounters on `Drifters` / `Adventurers` using `SitDownTalks` and `TalkBook`, feeding into `Company`.
  Notes:

- [x] **Tavern heckles, buying a round & non-lethal bar brawls** `M` ^kc-tavern-brawls
  Rowdy or prejudiced tavern patrons sometimes heckle a newcomer's scars, prosthetic limb, or blood over speech bubbles. You can defuse the room by buying a round (lifting hearts and loosening local rumours), trade barbs, or settle it in a bare-handed fist brawl where the tavern truce lets a fair fistfight run until someone goes `Downed` — only drawing a weapon turns the whole tavern on you.
  For us: extends `Taverns`, `Adventurers` (`#spares` truce), `Hails`, `Prejudice`, and Powers bare-handed `Boxing` / `Downed`.
  Notes:

- [x] **Short-term mercenary bodyguard & outpost-guard contracts** `M` ^kc-merc-contracts
  Hire a mercenary captain and a small squad in a tavern or outpost on a fixed 1–3 day contract without needing MCA hearts or permanent `Company` management: pick **"Bodyguard me on the road"** (escorts you through dangerous territory) or **"Guard my home / settlement"** (marches to your house or player haven and patrols it against raids until paid days run out).
  For us: a fixed-term contract option on `Adventurers` / `TalkErrands` riding `Formations` alongside permanent `Company` troops.
  Notes:

- [x] **Companion road banter & reactive survival remarks** `M` ^kc-companion-banter
  Recruited `Company` companions and hired adventurers occasionally trade short 2–3 bubble exchanges with each other on the march and call out contextually when entering ruins or hostile borders, spotting a major threat, surviving a fight on crippled limbs, or running low on rations.
  For us: builds on `Overheard`, `BubbleTalk` and `Earshot` (so nearby bubbles stay capped and readable) for active followers in `Company`.
  Notes:

### Trade, field triage & player-home visits

- [x] **Passing patrol triage & lasting gratitude for bandaging strangers** `S` ^kc-field-triage
  Friendly patrols, caravan escorts and wandering healers who come across you or a traveller `Downed` after a wild fight step over to staunch bleeding wounds, pull you clear of danger, and exchange a short word when you wake — and bandaging a wounded stranger or broken caravan guard on the road yourself earns personal gratitude, coin, or merchant discounts next time you meet.
  For us: expands `FieldMedics`, `Rescue` and `Rescues` to passing patrols/`RoadTraders`, and records player first-aid on Powers `Bleeding` / `Wounds` in `Recollections` and `Deeds`.
  Notes:

- [x] **Shopkeeper closing-time warnings, thief memory & regular haggling** `S` ^kc-shopkeepers
  Shopkeepers and stall holders call out closing-time warnings at dusk (escalating to `Trespass` if you refuse to leave and lurk indoors after dark), remember anyone caught pickpocketing or fenced with stolen goods by barring service until restitution is paid, and let trusted high-reputation regulars or caravan suppliers haggle a discount on bulk trades.
  For us: connects `ShopStalls` and `TownTrades` with `Trespass`, `Pickpocket`, `StolenGoods` and `Recollections`.
  Notes:

- [x] **Tax collectors, faith inspectors & tribute demands at player homes** `L` ^kc-base-visitors
  Settle a house, farmstead or player haven inside or bordering a realm or camp's reach and an envoy physically walks up to hail you at the door: a royal tax collector asking hearth dues, a Faith-creed cleric inspecting your household's devotion, or a neighbouring bandit chief demanding tribute — pay, talk them down through reputation/faith, bluff, or refuse and prepare for an enforcement party or raid.
  For us: brings `Approaches` / `AskHails` envoys to `HouseOrders` homes and player realms, linked to `Factions`, `RealmFaiths` and camp raids.
  Notes:

## Faction & territory loops (beyond single conversations)

### Conquest & settlement work

- [x] **Capturing & garrisoning camps or towns, with leader-fall world shifts** `L` ^kc-city-takeover
  Bringing down or capturing (`Bounties` / `Captures`) a bandit/orc camp chief or a rival settlement's ruler shifts local territory instead of only clearing mobs: a neighbouring ally can march a garrison in to occupy the site, leaderless remnants splinter into desperate road ambushes, or your own `Company` / player realm can claim and hold the captured ground against counter-sieges.
  For us: extends `BanditCamps`, `Camps`, `Sieges`, `Bounties` and `Wars` with occupation states and counter-attack waves.
  Notes:

- [x] **Standing work orders for hired folk at a player home or haven** `L` ^kc-work-orders
  Assign hired `Company` folk or settlers at your own home/haven an ordered priority list of chores (tend crops, haul to `Storage`, mend gear at the anvil, cook from raw stores, stand watch) so they automatically fall back down the list as materials arrive or run out, matching how town workers run `StockOrders`.
  For us: a player-facing priority queue bridging `Company`, `TownWork`, `WorkScenes` and `StockOrders` without adding land-claim beacons.
  Notes:

## Already ours

These parts of KenshiCraft's public feature set are already built natively in our 26.3 Fabric pack, so they aren't listed as new rows above:

**Limb combat, bleeding, knockouts & ragdolls:** Powers `Wounds`, `LimbBoxes`, `LimbHearts` and `LimbUse` (per-part health, crippled arm/leg penalties, hopping on one leg and crawling with none), `Bleeding` / `BleedOut` / `BleedComa`, `Dismember` and `HangingLimbs`, `Downed` / `DownedFight` / `DownedCrawl`, `Carry` (shoulder-carrying downed people), and Kitchen `PhysicsWorld` / `RigidParts` ragdolls and `PlayerCorpses`.

**Prosthetic limbs & implants:** Powers `Prosthetics` and `ProstheticForging` (wooden, iron, and `RigLimbs` forged at the smithing anvil and drawn on missing limbs via `ProstheticLayer`), plus Steam Town brass `Implants` and Kingdoms `ImplantFitting`.

**Guards, bag searches, tolls, arrests & bounties:** Kingdoms `Approaches` (guards halt strangers, search packs, demand tolls, test loyalty, offer wager bouts; villagers confront suspected thieves), `Arrests` (guards call criminals to surrender and march them to the ruler for public sentencing, or judge downed looters dropped at their feet), `Bounties` and `BountyBoard` (physical pinned notices, last-seen coordinates, carrying a downed target or severed head to the ruler), `Smuggling` (contraband carts and guard busts), `Provenance` and `StolenGoods`, and `Unmasking`.

**Social hails, prejudice, captivity & squads:** Kingdoms `Hails` and `HailsClient` (lock-on dot and talk wheel from afar to greet, compliment, antagonize, defuse, or provoke a 1v1), `Prejudice` and `Purists` (human vs. non-human blood prejudice, Bio-built revulsion, non-human `Havens`), `Captives` / `CaptorTalk` / `PrisonTalk` / `Slaves` / `Captures` (hogtying with `Lasso` and cutting free), `Drifters` and `Adventurers` (multi-heritage tavern truce and hiring), `Company` and `FollowersScreen` / `QuickOrders` / `Formations` (wages, supply chests, patrol routes, formations), `Caravans` / `RoadTraders` / `RoamingCaravans`, and `Simple Voice Chat` + `Voice Physics` + `ProximityChat` + `Earshot`.
