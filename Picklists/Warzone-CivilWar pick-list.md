---
type: picklist
source: Andy's video transcript on Battleworld's Warzone domain (Secret Wars: Civil War)
url: none given (transcript pasted in chat)
licence: Marvel, all rights reserved · verdict: ideas only, our own words, names and looks
status: picked
created: 2026-12-29
tags: [inbox, picklist, warzone, pangaea]
picked: 2026-12-29
---

# Warzone (divided-land civil war): pick-list

Ideas pulled from your Warzone / Civil War Battleworld video transcript, checked against the released pack (Powers 0.40.19, Kingdoms 0.27.23). Verdict up front: **ideas and story shapes only** — no Marvel names, characters, places or looks go into the mod, and anything we already have is listed at the bottom instead of repeated. Nothing here is built yet.

Tick what you want and add a note under any row. Sizes: S is small, M is a normal pull request, L is several.

## Questions

### Where should the divided land live? ^where
**Andy's answer:** Both: a new Other Overworld and a Pangaea piece ^both
In the video, Warzone is one domain split in half on Battleworld. We have both alternate Overworlds (`Others`) and the joined land (`Pangaea`), plus warring realms on Reason itself.
- (*) **Both: a new Other Overworld and a Pangaea piece** ^both
  You can reach it as its own world whose civil war never ended (alongside the Hush, the Spared and the Quick), and if the lands join it lands as one split piece with two rival lords.
- ( ) **On Pangaea only** ^pangaea
  Lives on the joined land (`PangaeaHolds`) as a split domain with two rival lords staring across a ruined border.
- ( ) **Two rival realms on our own Overworld** ^overworld
  Plays out between two Kingdoms realms (`Factions`, `Wars`) right on Reason, with no extra dimension.
- ( ) **A new Other Overworld only** ^otherworld
  Joins `Others` as a single divided world you can fly to or have fall on you.

### How hard should the power-silencing bomb hit players? ^bomb-effect
**Andy's answer:** Long silence that can be undone ^reversible
This only matters if you tick "The power-silencing device". In the video, Bell Curve permanently strips every non-tech power in the domain — heroes, villains and infiltrators alike.
- (*) **Long silence that can be undone** ^reversible
  Shuts off non-tech powers in the blast (`Powers.addSilencer`) for several days or until a healer/quest restores them; gear, tinkering and nanite tech keep working. Nobody loses their power forever by accident.
- ( ) **Temporary field, like a wide dampening brew** ^temp
  Silences non-tech powers for several minutes in the blast zone (on top of `Dampening`), built as a tactical weapon for big fights and ambushes.
- ( ) **Permanent strip in the story climax only** ^story-only
  Only strips NPCs (and unmasking shapeshifters) permanently at the end of the war quest; players caught in it are silenced briefly instead.
- ( ) **Permanent strip for everyone caught in it** ^permanent
  Closest to the video: anyone in the blast loses their non-tech power for good (like `GivingUp`), unless they earn a power again.

### Who are the shapeshifters pulling the strings behind the war? ^shifters
**Andy's answer:** A cabal of Sylvan changelings ^changelings
This only matters if you tick "A shapeshifter cabal keeping both sides bleeding". We already have Sylvan changelings wearing borrowed villager faces and voices (`BorrowedFaces`, `ChangelingVoices`).
- (*) **A cabal of Sylvan changelings** ^changelings
  Builds on our own changelings: a stranded, organized band replacing advisers on both sides to bleed the realms dry and claim what's left.
- ( ) **A new off-world shapeshifter remnant** ^remnant
  A separate stranded people from a lost world on the Far Shore or Pangaea, hiding in borrowed faces. New lore for you to approve before building.

## The divided land and its two rules

### Borders and ideology
- [x] **A land split in two across a scarred Divide** `L` ^wz-split-land
  In the video: a disaster six years ago split the country in half across a cratered no-man's-land ("the Divide") — one side small, cramped and tightly run, the other wide, sparse and loosely held.
  For us: two contrasting halves separated by a ruined neutral strip with a parley spot in the middle and hidden bunkers underneath (`Others` or `PangaeaPlan`, per your answer above).
  Notes:

- [x] **Registered realms vs. two-law realms for the gifted** `M` ^wz-two-laws
  In the video: one side registers everyone whose powers awaken and sends them to a state training hall; the other has only two laws ("hurt no one, help when you can") and lets towns govern themselves.
  For us: two realm stances toward powers (`Factions`, `GiftedCostume`, `Wardens`). A strict realm's guards challenge unregistered power use and press you to register at a hall; a free-law realm leaves you alone until you harm an innocent.
  Notes:

- [x] **Ruthless hunter squads for broken oaths ("Punishers")** `M` ^wz-enforcers
  In the video: try to break the free side's two laws and its regular champions come; actually hurt someone and a harsh paramilitary squad hunts you down.
  For us: an escalating enforcer squad on free-law realms (built like `Wardens` + `Assassins`) that relentlessly hunts gifted killers who break the realm's peace, separate from ordinary town guards.
  Notes:

- [x] **Cross-border trade bans and resource starvation** `M` ^wz-embargo
  In the video: the overlord forbids crossing between domains, but recognized barons can trade outside — letting one side starve a rogue rival of supplies until they bargain land for food and gear.
  For us: adds supply pressure and cross-piece trade vs. embargoed rogue lords to `PangaeaHolds` and `Envoys`/`Wars`, driving desperate supply raids and land-for-resources offers.
  Notes:

- [x] **Gifted highwaymen stalking the no-man's-land road** `S` ^wz-highwayman
  In the video: a powered outlaw lurks along the neutral Divide road, ambushing travellers from both sides and looting them until he's captured alive.
  For us: rare powered road-ambushers (`GiftedCostume`, `ZFighterRogue`) along war borders and the Divide who prey on caravans from either side, with live-capture bounties (`Bounties`, `Breakouts`).
  Notes:

## The sabotaged peace talks and the secret war

### Parley, espionage and conspiracy
- [x] **Sabotaged peace talks on neutral ground** `L` ^wz-parley-shot
  In the video: rival leaders meet in the Divide with a grieving civilian mediator and trusted seconds; one brings a rival's family as a "kind gesture" that rattles them, then a distant shot kills the mediator and blows up the truce.
  For us: a multi-step story scene on `Staging`/`TaleCutscenes` and `Council`. Both leaders blame each other for the shot, opening an investigation where you decide whether to prove it was a setup.
  Notes:

- [x] **Far-shot sniper trail and hired-gun hunt** `M` ^wz-sniper-trail
  In the video: a sharpshooter fires from miles away so the shot appears to come from one side's own ground; tracking the line of fire leads to a hired killer who isn't the real mastermind.
  For us: a long-range assassin hunt (`Assassins` + rifle/longbow shot markers): follow the sightline and tracks to a ridge perch, subdue the shooter (`Breakouts` / downed questioning), and trace who hired them.
  Notes:

- [x] **Border checkpoints, forged papers and curfew screening** `M` ^wz-checkpoints
  In the video: crossing into rival territory takes forged identity papers and a cover profession, and arriving after hours triggers secondary screening by an aging telepath — whose slipping focus is itself a clue.
  For us: wartime gate checks (`WarAlert`, `BorderClashes`), forged travel papers from a speakeasy or underworld contact, and a curfew seer (using `CortexMind` / `Wariness` checks) you can bluff, sneak past, or notice is compromised.
  Notes:

- [x] **Two-way spy missions: find the mole or raid the foundry** `M` ^wz-spy-missions
  In the video: while one side sends an investigator undercover to uncover who broke the peace, the other sends a small strike team across the border to steal scarce weapon parts from an enemy workshop.
  For us: paired war contracts (`WarParties`, `CaptainSchemes`) letting you take a stealth investigation in rival territory or join a small strike team slipping past patrols to loot a foundry.
  Notes:

- [x] **The anomaly board: spotting an impossible chain of disasters** `S` ^wz-anomaly-board
  In the video: mapping the war's timeline shows too many wildly out-of-character events in a row (an honourable ally blowing up a prison, a failed coup, a sniper at peace talks), proving a hidden third hand.
  For us: a clue-gathering beat at a ruler's war table (`RulersDesk` / `Journal`): bring back three or four odd reports from both sides to reveal the pattern and convince a stubborn ruler they're being played.
  Notes:

- [x] **A shapeshifter cabal keeping both sides bleeding** `L` ^wz-cabal
  In the video: stranded shapeshifters replace a "dead" ally and a trusted commander on opposite sides, sabotaging every truce so the realms wipe each other out — slipping only when one says something the real person would never say.
  For us: extends `BorrowedFaces` and `CaptainSchemes` into a coordinated pair of impostors embedded in two warring courts, issuing false orders and dropping subtle out-of-character lines you can catch and unmask.
  Notes:

- [x] **Feigned battle and the shared-vision climax** `L` ^wz-climax
  In the video: once both rulers know they're watched, they keep pretending to fight while sneaking to the bunker; one must trust their bitter enemy enough to drop their army's mental shields so a seer can show everyone the truth at once — ending with both leaders setting off the damaged device by hand and a mediator uniting the land.
  For us: the finale of the split-land story on `Staging` and `Wars`: persuade a rival commander to drop their wards, turn a live battle into a joint charge into the bunker, and let named leaders die (matching your Comic Story Quests rules) so a mediator takes over.
  Notes:

## Tech, traps, bosses and combat tricks

### Defences, weapons and foes
- [x] **Perimeter sentries that stop at the city wall (and turning their blast on themselves)** `M` ^wz-sentries
  In the video: giant border Sentinels kill intruders outside the Iron on sight, but won't fire inside the city itself; an agile fighter webs a sentry's firing hand and jumps behind it so it blasts its own head off.
  For us: heavy border automatons (alongside `SkyWarden` / `SentryDrone`) guarding a realm's outer strip that stand down once you slip inside the city gate — plus counterplay where webbing (`WebTraps`) or binding their arm turns their shot back on them.
  Notes:

- [x] **Tracking drones you can down with weather, loot for logs, or hurl back** `M` ^wz-scout-drones
  In the video: a tracking drone follows a killer's trail until a storm freezes its circuits; defenders rip out its memory core for intel, then crush the shell and throw it back through the sender's window as a threat.
  For us: extends `SentryDrone` / `ClockworkHornet`: scout drones sent after border-crossers freeze in lightning or storm powers, drop a readable core showing who sent them, and can be smashed or hurled back as a warning.
  Notes:

- [x] **The power-silencing device ("Bell Curve")** `L` ^wz-silencer-bomb
  In the video: a scarce-resource weapon that neutralizes every non-tech power at once — tested first on a captive outlaw, then armed as a final bomb deep in the Divide.
  For us: a craftable or quest-built dampening engine/bomb on top of `Dampening` and `Powers.addSilencer` that shuts off innate powers across a wide radius while sparing gear, tinkering and nanite tech (severity set by the question above).
  Notes:

- [x] **The puppeted foundry boss (rejected mechanical arms)** `M` ^wz-puppet-boss
  In the video: a crime boss running the weapons factory bolted a dead inventor's mechanical tentacles onto his own spine; the arms rejected him, fried his mind, and now pilot his husk around the workshop.
  For us: a foundry mini-boss using our existing mechanical back-arm look (`BackLegs`): even after the host should be down, the rogue arms keep puppeting the body until broken, dropping rare tinkering or nanite salvage.
  Notes:

- [x] **Mental wards that block mind-reading** `S` ^wz-mind-wards
  In the video: one whole faction wears psychic blocks so the rival's telepath can't scan their minds or send visions until the blocks are lowered on purpose.
  For us: a charm or helm ward (bauble or enchantment) that blocks `CortexMind` reads and seer probes — and can be dropped deliberately by an ally to receive a shared vision or scout ping.
  Notes:

- [x] **Banishment prison in a hostile pocket and the rift-blast breakout** `L` ^wz-rift-prison
  In the video: a brutal prison built inside an antimatter realm (only reachable through one specialized portal) whose self-destruct tore through an escaping teleporter's rift and devastated a city.
  For us: a high-security pocket vault (`Within`/`Others`-style hold reached only through a warden's gate, beside town cells in `Breakouts`) for dangerous powered captives — where sabotaging the gate during a breakout triggers a massive rift blast at the exit.
  Notes:

- [x] **Ally throw ("fastball special") onto foes or sky ships** `M` ^wz-ally-throw
  In the video: a hulking brute hurls a teammate straight across the battlefield onto an enemy flying warship.
  For us: lets a heavy/strong player (or high-rank Solmeri/brute) pick up a willing teammate (on top of our body-carry) and launch them across a gap or up onto a sky ship's deck, with fall-damage grace on landing.
  Notes:

- [x] **A hidden last-resort tech charge when stripped of gear** `S` ^wz-hidden-charge
  In the video: captured without his armor deep underground, the inventor reveals he kept a salvaged piece of old weapon tech hidden on himself to fire a surprise blast and break free.
  For us: a single-use concealable Tinkerer/Nanite panic-charge (bauble or hidden piece) that still fires once even when disarmed or stripped of armor in a cell (`Breakouts`), buying a window to escape or call your pod (`NanitePod`).
  Notes:

- [x] **A dual-trait feral brute champion** `S` ^wz-feral-brute
  In the video: the war's Hulk turns out to be a clawed, regenerating berserker with a giant's strength — an unexpected twist on a heavy hitter.
  For us: a rare named war-champion (`Captains` / `ZFighterRogue`) combining two normally separate kits (hulk slam + rapid regen and claw strikes), showing up as a surprise heavy hitter in late-war battles.
  Notes:

## Already ours, so not listed

The joined land with rival lords raiding each other (`Pangaea`, `PangaeaHolds`, `PangaeaRules`, `PangaeaCamps`) and a hands-off overlord above them (the Gatekeeper). Rulers' councils, treaties, wars and border clashes (`Council`, `Envoys`, `Wars`, `WarAlert`, `WarParties`, `BorderClashes`). Shapeshifters wearing villager faces and voices (`BorrowedFaces`, `ChangelingLures`, `ChangelingVoices`, `MirageFace`) and planted spies you can unmask (`CaptainSchemes`). Calling an armor suit to yourself from storage (`NanitePod`, `NaniteChamber`), four mechanical back legs (`BackLegs`, `BackLegsServer`), web glider wings (`WebGlideKick`) and twin batons (`TwinBatons`). Scout and combat drones (`SentryDrone`, `ClockworkHornet`), mind-reading (`CortexMind`), single-target power dampening and permanent release (`Dampening`, `GivingUp`, `Powers.addSilencer`), real jail cells and breakouts (`Breakouts`, `JailQuests`, `PrisonTalk`), hired assassins (`Assassins`), flying sky ships, and the cutscene engine (`Staging`, `TaleCutscenes`).

## Left out of this list

Marvel's characters, teams, places and lines (Captain America, Iron Man, Spider-Man, She-Hulk, Black Panther, Skrulls, Professor X, Emma Frost, Storm, Magneto, Bullseye, Kingpin, Doc Ock, Sandman, Wolverine-Hulk, God Emperor Doom, Stamford, St. Louis, Prison 42 by name) — shapes and mechanics only, built under our own names and lore. Picking up a fallen teammate's weapons mid-raid already happens naturally when gear drops on death. The off-screen failed coup by a third villain (Norman Osborn) is folded into the anomaly-board clues (`wz-anomaly-board`) rather than split into its own row.
