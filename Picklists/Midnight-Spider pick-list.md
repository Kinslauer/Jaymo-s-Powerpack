---
type: picklist
source: Variant Comics — Midnight Spider-Man #3 breakdown (YouTube transcript)
url: none given (transcript pasted in chat)
licence: Marvel, all rights reserved · verdict: ideas only, our own words, names and looks
status: waiting-for-picks
created: 2026-12-30
tags: [inbox, picklist, web, body-horror, mutation, kingdoms]
---

# Tainted Spider & Syndicate Labs (Midnight Spider-Man #3): pick-list

Ideas pulled from your Midnight Spider-Man #3 breakdown transcript, checked against the released pack (Powers 0.40.19, Kingdoms 0.27.23). Verdict up front: **ideas, mechanics and story shapes only** — no Marvel names, characters, corporations or looks go into the mod, and what we already have (the slow Crater Spider bite, Web Slinger, symbiotes, awakening dreams, alchemical corruption and body-language checks) is listed at the bottom instead of repeated. Nothing here is built yet.

Tick what you want and add a note under any row. Sizes: S is small, M is a normal pull request, L is several.

## Questions

### Where should the body-horror chest-spider mutation live? ^mut-home
Right now a `CraterSpider` bite wakes a clean Web Slinger (`SpiderBite`), and `Fate` handles each power's corrupted branch.
- (*) **As Web Slinger's corrupted or rare tainted-spider path** ^web-corrupt
  A normal Crater Spider still wakes ordinary Web; a lab-tainted arthropod (or corrupting Web through `Fate`) gives you the embedded parasite, three-substance blood chemistry and feral spider form.
- ( ) **A separate parasite curse/affliction anyone can catch** ^affliction
  Lives on `Afflictions` / `Mutation` outside Web: raid the wrong syndicate lab and get stuck with a living chest-parasite that grants terrifying strength and spider limbs until managed or purged.
- ( ) **Only on NPC bosses and questlines, never on players** ^npc-only
  Keeps players' Web Slingers clean while using the body-horror mutation for syndicate victims and arthropod-carrier bosses.

### How rough should the blood-chemistry maintenance be? ^mut-control
This only matters if players can carry the parasite (`ms-parasite` / `ms-blood-chem`). In the issue, leaching mutagen lets the spider's own antitoxin knit the host back to human — skip maintenance and you mutate back.
- (*) **Manageable rhythm (brew or visit a healer every few days, or tame it late)** ^rhythm
  Leaching mutagen every couple of game days keeps you looking human while preserving the healing antitoxin; neglect it and feral shifts creep in, until mastery lets you shift at will.
- ( ) **Light toggle: only flares under low health, rage or darkness** ^flare
  No recurring upkeep chores — the monstrous form bursts out when you're cornered, gravely hurt, or choose to unleash it.
- ( ) **Strict horror survival: constant upkeep and shifting mutations** ^strict
  Closest to the comic: mutagen climbs steadily, and each uncontrolled flare can bring a different twisted trait until a healer sedates and leaches you.

### Who runs the shady contract-and-lab syndicate in Kingdoms? ^syndicate-fit
This only matters if you tick the syndicate rows (`ms-body-contracts`, `ms-bug-bosses`, `ms-four-hands`).
- (*) **A wealthy merchant/alchemist house bribing a kingdom's guard captain** ^house
  Fits our medieval-to-tinkerer world (`Factions`, `Bounties`, `AlchemistJournal`): a rich guild house buying off local watch captains to hide its cellar laboratories.
- ( ) **Rogue Tinkerers and expelled alchemists working out of hidden compounds** ^rogues
  Ties straight into our existing Mad Tinkerer / expelled alchemist lore (`AlchemistJournal`, `ContractLairs`) as a secretive network outside any one crown.

## The Parasite and Body-Horror Web

### Mutation, senses and blood chemistry
- [ ] **The embedded chest-parasite and three-substance blood chemistry** `L` ^ms-parasite
  In the video: a mutated spider embeds itself straight into the host's chest and nervous system, pumping three substances — a strength-warping mutagen, a trauma-mending antitoxin and mysterious living black cells.
  For us: a visible chest-parasite state (on tainted Web or `Afflictions`) where mutagen boosts strength and warps the body, antitoxin steadily mends wounds/limb trauma (`Wounds`), and a dormant third black-cell seed hints at a deeper symbiote/dark bond.
  Notes:

- [ ] **Feral spider metamorphosis (splitting limbs, mandibles, all-fours sprint)** `L` ^ms-feral-form
  In the video: when cornered or triggered, red sparks surge and the host swells into a hunched, bone-ridged beast with splitting extra limbs and a hinged mandible jaw — feral at first, potentially usable at will once mastered.
  For us: a monstrous transformation (building on our all-fours `HungerPose` / `WebBehemoth` body style) with savage ripping strikes and wall-skittering, risking a short feral frenzy until the player learns to command it.
  Notes:

- [ ] **Photophobia, dark-sight and animals panicking around you** `S` ^ms-dark-senses
  In the video: lab animals freak out the instant the mutated host is nearby, bloody footprints trail from the window, and bright lights physically hurt his splitting eyes.
  For us: while mutagen is high, bright light/sunlight causes mild eye-glare while deep dark grants keen vision; nearby passive animals bolt in panic, and wounded flares leave brief blood tracks.
  Notes:

- [ ] **Webbing over light sources and switches** `S` ^ms-web-lights
  In the video: to keep his mentor from turning the lights on, Peter shoots a wad of webbing straight over the wall switch.
  For us: a handy general Web Slinger trick (`WebTraps`) — shooting a web at a torch, lantern, lamp, lever or button seals and dims/locks it for a few seconds until cleared.
  Notes:

- [ ] **Mutagen leaching and shifting relapse mutations** `M` ^ms-blood-chem
  In the video: a friendly doctor sedates the host and leaches enough mutagen out that the parasite's own antitoxin pulls him back to normal — but levels keep creeping up, and relapsing doesn't always mutate you the same way twice.
  For us: a leaching draught or healer procedure that resets your mutagen meter (letting your built-in antitoxin restore human looks), while letting it overflow triggers a rolled minor mutation/flare.
  Notes:

- [ ] **Knockout / sedative gas bombs (subdue feral allies alive)** `M` ^ms-sedative-gas
  In the video: when Peter goes feral in the lab, Connors seals himself in a safe room and floods the lab with knockout gas to put both host and parasite to sleep without killing them.
  For us: craftable Alchemy/Tinkerer sedative smoke flasks that fill an enclosed room and put feral hosts, rampaging werewolves (`BloodFever` / wolves), or dangerous captives to sleep non-lethally.
  Notes:

- [ ] **Monochrome "beast within" nightmare dream** `M` ^ms-inner-dream
  In the video: while sedated, Peter dreams in stark black-and-white of fleeing a monster through the woods until his own hero confronts him — "the beast is not behind you, it is within you" — and strikes him down, waking him as spiders burst out.
  For us: a short monochrome nightmare sequence on `DreamCall` / `Staging` when sleeping off a first mutation or corruption surge, confronting an apparition of a mentor or hero before jolting awake.
  Notes:

- [ ] **Creeping purple-vein blood taint from exposure** `S` ^ms-vein-taint
  In the video: even a bystander who wasn't bitten ends up with purple veins spreading under her skin from handling the aftermath of the attack.
  For us: an `Afflictions` exposure taint caught from mutant blood or lab vats without protective gloves/gear — visible purple veins giving a brief strength bump alongside creeping instability until cured with antitoxin.
  Notes:

## The Syndicate Labs and Arthropod Horrors

### Bosses, alchemy and bought law
- [ ] **Arthropod-carrier horror bosses ("Tarantula", "Scorpion", "Centipede")** `L` ^ms-bug-bosses
  In the video: raw mutagen liquefies human test subjects, so the mad scientist uses mutated arthropods (tarantulas, scorpions, centipedes) as living carriers — bolting an impossibly surviving guard open and dumping mutant spiders onto him to forge a monstrous Tarantula.
  For us: hidden underground syndicate labs (`ContractLairs` / `Contracts`) with grotesque carrier bosses — a spider-swarming **Tarantula** horror, a plated **Scorpion** brute and a segmented **Centipede** stalker — plus a "missing loved one turned monster" rescue-or-mercy hook.
  Notes:

- [ ] **Arthropod-filtered alchemy (jarred carriers)** `M` ^ms-jar-alchemy
  In the video: the breakthrough is that arthropods survive toxic alchemical cocktails that kill mammals and translate them into usable mutagens and antitoxins.
  For us: extends `CraterSpider`'s glass-jar idea — jar a cave spider, scorpion or centipede and feed it flux/reagents to distill rare high-tier mutagen or antitoxin vials without direct corruption.
  Notes:

- [ ] **The frail mastermind with four synchronized thrall "arms"** `M` ^ms-four-hands
  In the video: this version of the mad scientist has withered, underdeveloped limbs of his own, so four brainwashed, augmented assistants move in eerie unison as his four physical "tentacles."
  For us: a distinctive lab boss — a frail tinkerer behind a ward who never strikes directly while four linked thralls fight in lockstep (carrying saw, shock prod, needle and shield); breaking the control device or dropping the thralls leaves him helpless.
  Notes:

- [ ] **Body-ownership contracts, bought guard captains and the rogue constable** `M` ^ms-body-contracts
  In the video: agents wave a fine-print contract claiming a recruit's home, body and blood as company property, and a bribed police captain orders an honest officer to stand down — pushing her to investigate off the books.
  For us: a Kingdoms crime storyline (`Bounties`, `JailQuests`, `Factions`): a rich house recruits desperate townsfolk (and tempts players with easy coin) into predatory contracts, sending masked collectors while a bribed guard captain waves patrols away — until an honest constable hires you off the record to bust their labs.
  Notes:

## The Treacherous Banquet (Side-Story Quest)

### Court intrigue
- [ ] **The unannounced overlord's visit and the "sloppy retinue" tell** `M` ^ms-feast-trap
  In the video (the manga side-story): a lord receives sudden word of an unannounced visit from the Shogun, insists on greeting him unarmed under his roof, while his loyal guard spots from the ridge that the approaching soldiers march slovenly and swagger — proving it's a trap — and must stay unarmed while guarding the lord's child.
  For us: a tense Kingdoms court quest (`Staging`, `Council`, `Wardens`, `Wariness`): an overlord's retinue arrives unannounced at a friendly hall; watching their sloppy, swaggering body language lets you spot the ambush early, while house-guest law bars drawing weapons until they make their move against the lord's heir.
  Notes:

## Already ours, so not listed

The slow Crater Spider bite with fever, pounding heartbeat, wall-sticking and danger sense (`CraterSpider`, `SpiderBite`). Awakening and ancestral dreams (`DreamCall`, `AncestralDream`). Autonomous takeovers, big beast bodies, limb and eye mending, and black symbiote strains (`WebSymbiote`, `WebSymbioteBond`, `WebSymbioteMend`, `WebBehemoth`). Alchemical corruption, flux puddles and purifying draughts (`Corruption`, `FluxCorruption`, `PurifyingDraughtItem`, `Cures`). Reading NPC body language (`Wariness`), "the monster that was a person" contracts (`Contracts`, `ContractLairs`), dismemberment (`Dismember`, `Wounds`), and the cutscene engine (`Staging`, `TaleCutscenes`).

## Left out of this list

Marvel names, characters, corporations and locations (Midnight Spider-Man, Peter Parker, Kurt Connors/Lizard, Felicia Hardy, Misty Knight, Oscorp/Norman Osborn, Octavius, Mac Gargan/Scorpion, Anton Rodriguez/Tarantula, Max Dillon/Electro, Uncle Ben, Empire State University, Fugitive Peerless/Oishi/Lord Noro) — ideas, mechanics and story shapes only, built under our own names, looks and lore. The video's comic giveaways, Arena Club Pokemon slab pack sponsor segment (Dark Celebi / Blaziken V-Max), and comparisons to DC's Absolute Universe.
