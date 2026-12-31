---
type: picklist
source: Comicstorian — King in Black Full Story Omnibus (YouTube transcript)
url: https://www.youtube.com/watch?v=o1PFtpaKnTE
licence: Marvel, all rights reserved · verdict: ideas only, our own words, names and looks
status: picked
page: https://claude.ai/artifact/Haj2iqCqiJsWuNH3esb3jV (db picks/answers)
picked: 2026-12-30
created: 2026-12-30
tags: [inbox, picklist, symbiote, black-reef, king-in-black]
---

# Reef King Invasion (King in Black): pick-list

**Use the page, not the ticks below:** [Reef King invasion picks](https://claude.ai/artifact/Haj2iqCqiJsWuNH3esb3jV) is this list checked against Powers 0.41.20, and Andy's saved picks are there. The rows keep the same ids. The build is handed over (2026-12-31): start from [[King-in-Black-Plan]], which has his answers and his ticked rows. 15 of the 25 are in the game, 5 are in open PRs and 5 are left. What follows is the first draft, which was checked against an older version.

Ideas pulled from the full King in Black omnibus transcript, checked against the released pack (Powers 0.40.19, Kingdoms 0.27.23). Verdict up front: **ideas and mechanics only** — no Marvel names, characters, places or looks go into the mod. We already have the Black Reef (`ReefWorld`), the Reef King (`ReefKing`), Black Reef Drakes (`ReefDrake`), the Living Blade (`LivingBlade`), Xenophages (`Xenophage`), and black/red/white symbiote strains, so this lists only what would grow them into a full blackout crisis and its side-stories. Nothing here is built yet.

Tick what you want and add a note under any row. Sizes: S is small, M is a normal pull request, L is several.

## Questions

### How should the Reef King's blackout invasion begin? ^trigger
Right now `ReefKing` waits quietly on his throne on `ReefWorld` until you fly out to him.
- (*) **When you wake the Reef (beat a red hive or challenge the Reef King once)** ^wake
  Keeps early worlds safe: once a player clears a red `WebHive` or confronts the Reef King on `ReefWorld`, he answers by coming to Reason himself.
- ( ) **A rare late-world crisis, like an incursion** ^timed
  Arrives on its own after enough days of play once space travel is open, preceded by omens (stars dimming, bonded hosts feeling dread).
- ( ) **Only as a player-triggered story chain** ^quest
  Never hits a world out of the blue; begins only when someone plugs into a Hive Spire or starts the blackout questline.

### What happens when a bonded symbiote player faces the Reef King? ^king-vs-host
In the video, Knull can command or rip a symbiote straight off its host and drag it back into the Hive.
- (*) **A takeover struggle you can win (and recover it if you lose)** ^struggle
  He tries to seize or tear your symbiote loose (`WebSymbioteBond`), turning it into a fierce struggle; even if torn away, you can reclaim it during the fight or inside the Hive.
- ( ) **Whispers and stronger takeover surges, never stripped outright** ^whispers
  You hear his voice and fight harder surges near him, without ever losing your suit completely.
- ( ) **He strips it cleanly until you free it from him** ^strip
  Closest to the comic: challenging him head-on costs you your symbiote until you break his hold or claim the Light-bond.

### Should killing the Reef King for good let a player claim the Hive's crown? ^new-king
At the end of the story, defeating Knull makes Eddie Brock the new King in Black, ruler of the freed Hive.
- (*) **Yes — one crowned host at a time, with calm drakes and hive sense** ^crown-yes
  Defeating him permanently passes the Hive's crown to the victor: `ReefDrake`s and wild blobs leave you be, you can calm or call them, and you can purge black corruption off allies.
- ( ) **No — his death simply frees the Hive** ^crown-free
  Symbiotes stay independent; no player becomes their god-king, though beating him ends his 7-day rebirth (`ReefWorld#KING_REST`) and drops his full rewards.

## The Blackout Invasion

### The Reef King comes to Reason
- [ ] **The Living Sky Dome: eternal night over the Overworld** `L` ^kib-sky-dome
  In the video: Knull wraps the whole world in a living shell of symbiotes ("no more sun, no more stars, no more light") while symbiote dragons rain down and black goo blankets the streets.
  For us: a world-crisis sky layer (like `FallingSky` / `EnvironmentAttributes`) turning the sky pitch-black with shifting tendrils, sending down `ReefDrake` packs and creeping `WebSymbioteGooBlock` patches until the Reef King is beaten.
  Notes:

- [ ] **Bright lights act as drake beacons in the dark** `S` ^kib-light-beacons
  In the video: under total blackness, a lit-up ferry draws swarms of symbiote dragons straight toward it.
  For us: while the blackout dome is up, bright beacons, lit ships, campfires and lanterns pull roving `ReefDrake`s in — forcing towns to black out their lights or use lit choke points as bait.
  Notes:

- [ ] **Vampires marching at noon — and burning when the dome shatters** `M` ^kib-vampire-noon
  In the video: with the sun blotted out, vampires roam openly by day and cut a treacherous alliance — until the dome shatters at the end and sudden sunlight ashes everyone caught outside.
  For us: ties straight into our vampire courts (`CastleCourts`, `BloodFever`): vampires stalk freely during the blackout and offer uneasy aid, then any caught outdoors when the dome breaks in daytime burn up at once.
  Notes:

- [ ] **Possessed townsfolk, champions and beasts (free them, don't kill them)** `M` ^kib-possessed
  In the video: black goo swallows civilians, heroes, animals and even real dragons into the King's puppet army — and blasting the goo off frees them alive (a freed real dragon even carries Miles across the river).
  For us: extends `WebInhabit` during the blackout so fallen guards, champions, villagers and beasts rise as Reef puppets; hitting them with `WebSymbioteCleanse`, lightning or loud sound frees them alive, and every freed host weakens the Reef King.
  Notes:

- [ ] **Town Ward Sonic Amplifier: punching a sunlight hole in the dome** `M` ^kib-ward-hole
  In the video: Black Panther fires a tuned sonic emitter into Wakanda's shield, amplifying it into a shockwave that strips symbiotes across the city and punches a hole of real sunlight through Knull's dome.
  For us: ringing a great town bell or firing a sonic device into a town's ward (`WardMend`) sends out a cleansing shockwave and carves a safe shaft of daylight above that town.
  Notes:

- [ ] **Reef-corrupted Colossi (and hijacking one with a severed drake)** `L` ^kib-colossi
  In the video: Knull arrives inside colossal symbiote-armored Celestials; later Iron Man injects a dragon with Extremis to sever its hive link and uses it to hijack a Celestial as giant battle armor.
  For us: a towering black-coated colossus (at our `Colossi` scale) marches beside the Reef King — and a Tinkerer or Nanite user (`NaniteBody`) who overrides a stunned drake can wear it as temporary dragon-tech armor or briefly pilot a fallen giant.
  Notes:

- [ ] **Upgraded Reef King boss (winged phase, severing pull, avatars & sun-kill)** `L` ^kib-king-boss
  In the video: Knull flies on vast symbiote wings, rips Venom off Eddie, regrows his shattered jaw from goo, projects avatars far away, and is finally finished by stripping his symbiote and burning him in the sun.
  For us: elevates `ReefKing` beyond his throne on `ReefWorld`: winged airborne phase, symbiote-severing attack (`WebSymbioteBond`), fast goo regeneration unless countered with light/lightning/sound, and a final space/sun finish (`ZFighterSpace`) that ends his 7-day respawn for good.
  Notes:

## The Hive Mind, the Light-Bond and the Blade

### Deep symbiote lore and finale
- [ ] **The Hive Spire: plugging into the network (at a price)** `M` ^kib-hive-spire
  In the video: Venom descends beneath the city to a buried symbiote spire and links his mind to it to try to hijack the dragon horde — which also reveals what's coming and lets Knull hear him.
  For us: a spire grown beneath a mature `WebHive` where a bonded host can commune to sense every Reef threat nearby and scramble wild blobs — at the risk of drawing the Reef King straight to you.
  Notes:

- [ ] **Hive Purgatory ("Codex"): fighting back from inside the Hive after death** `L` ^kib-hive-purgatory
  In the video: when a long-bonded host dies, their "Codex" memory wakes inside the shadowy Hive alongside past hosts; they raid the "God Hive" to break out caged rebel symbiotes and ride a white anti-drake back to their own grave to revive.
  For us: a special death-escape sequence for deeply bonded symbiote players (`WebSymbioteBond`) who fall during the blackout: wake in a ghostly mirror of the world, free a caged pale drake from Hive guards, and crash back into your own grave/body to return alive.
  Notes:

- [ ] **The Light-Bond: a living symbiote of pure light** `L` ^kib-light-bond
  In the video: the ancient opposite of the symbiotes (the Enigma Force / God of Light) acts like a symbiote of pure light — battering the dark dome from space until carried through, reviving a chosen host, fusing two legendary weapons into a radiant battle-axe and burning away the King's darkness.
  For us: a temporary crisis-only bond (fitting Dawnborn / the Sun / The Truth): once someone opens a hole in the dome or flies into `ZFighterSpace` to bring it down, the Light bonds to a chosen champion, empowering their weapon with radiant cleaves and cosmic breath that breaks the Reef King.
  Notes:

- [ ] **The Soul-Prison Colossus tethered to the Living Blade** `L` ^kib-blade-tether
  In the video: Knull's Necrosword draws fuel from a headless Celestial corpse drifting between life and death that traps dead souls in repeating comforting illusions; cutting that tether with a ritual "needle of light" makes both the titan and the King mortal.
  For us: gives `LivingBlade` and `ReefKing`'s immortality a mythic quest: step into the between-realm to confront a headless soul-hoarding titan, see through its looping memory illusions, and weave a light-needle ritual to sever the blade's tether so the King can finally die.
  Notes:

- [ ] **Anti-Hive Shockwave and lingering whispers after being freed** `M` ^kib-anti-hive
  In the video: Dylan's touch blasts symbiotes off hosts and hurts Knull directly through the Hive link; meanwhile freed victims still hear Knull's whispers through cracks of self-doubt until they shake him off.
  For us: lets white-strain hosts (`WebSymbioteCleanse`), Light-bonded champions or dawn wards damage the Reef King every time they free a possessed ally — while recently freed players hear brief lingering Hive whispers (`WebSymbioteVoice`) until cleared or steadied by allies.
  Notes:

- [ ] **Accepting the Living Blade's darkness (star-forged blade awakening)** `S` ^kib-blade-accept
  In the video: the cursed star-forged Ebony Blade unlocks its true power only when its wielder stops pretending to be pure and owns their inner flaws, unleashing a beam that destroys one of Knull's avatars.
  For us: an awakening trial for `LivingBlade` (beyond feeding on kills and biting when hungry) that unlocks a dark cleave/beam able to break Reef armor and avatars.
  Notes:

## Combat Counters, Gear and Side-Stories

### Tactics, hunters, and wartime alliances
- [ ] **Lightning Harpoon and Flood-and-Shock team combos** `M` ^kib-shock-combos
  In the video: Spider-Man wires a ferry's generator into a makeshift harpoon to fry a sea-dragged dragon, and Namor floods the city square so Storm and Thor can electrocute the whole horde at once.
  For us: makes lightning/electric hits chain hard through water and wet symbiotes (`ReefDrake`, `WebSymbioteBlob`, possessed foes), plus a Tinkerer shock-harpoon that tethers and fries airborne drakes.
  Notes:

- [ ] **Web-steering a Drake and sonic-shatter peel** `S` ^kib-drake-steer
  In the video: Spider-heroes leap onto a diving symbiote dragon's back and web its jaws/eyes like reins to slam it into a wall, and heavy sound waves peel symbiotes off trapped friends.
  For us: lets a web slinger (`WebTendrils`) grapple onto a `ReefDrake`'s back during its mark/dive to steer it into terrain for an instant crash stun (`ReefDrake#CRASH`), and buffs loud sound sources (horns, drums, sonic emitters) to peel goo off inhabited mobs (`WebInhabit`).
  Notes:

- [ ] **Anti-Symbiote Enforcers ("Guardsmen") and shady hybrid labs** `M` ^kib-guardsmen
  In the video: a lab fields heavy green-armored "Guardsman" troopers (seismic sinkhole slams, anti-symbiote blasts) to hunt symbiotes while secretly grafting alien marrow into human captives.
  For us: an armored Tinkerer/Inquisitor hunter squad (heavy plate NPCs with shock-slam gauntlets and sonic blasters) who hunt bonded symbiote players after a Reef outbreak — guarding hidden labs with captive victims you can free.
  Notes:

- [ ] **One-use Anti-Goo Dive Capsules and Spectral Hound rescues** `M` ^kib-rescue-heist
  In the video: a crew of thieves dives straight into a giant symbiote orb to steal back a trapped sorcerer using short-lived anti-venom deployment suits and a ghost dog that sniffs out the captive inside.
  For us: craftable short-duration white-strain capsules (built with `WebSymbioteCanister` / white goo) letting non-symbiotes wade safely through thick Reef cocoons for a minute, paired with a spirit hound (`spirits`) that tracks trapped villagers or mages inside goo domes.
  Notes:

- [ ] **The Wild-Magic Shard Temptation (power with a price)** `M` ^kib-wild-shard
  In the video: gripping a splinter of the World Tree floods a thief with raw creation magic — vast power outside, while an avatar of wild magic tempts her inside her mind with power, riches and forced love until she chooses to let it go before becoming a worse disaster.
  For us: a desperate-measure relic (a splinter of raw magic) that grants a huge temporary power surge against Reef hordes while pulling you into temptation choices (`Staging`/dialogue) — drop it in time, or let it surge out of control and tear up the land around you.
  Notes:

- [ ] **The Life-Draining Undead Symbiote Boss ("Plague")** `M` ^kib-plague-boss
  In the video: Knull resurrects an ancient buried killer in an asylum basement with a special symbiote that drains the life force out of everyone nearby — even a werewolf and armed guards.
  For us: a dark mini-boss awakened in a crypt or prison basement (`Breakouts` / `CastleCourts`) during the blackout — a fast undead host whose aura siphons health and stamina from nearby fighters until staggered with light or sound.
  Notes:

- [ ] **Symbiote-infected Nether Demons and the Devil's Truce** `M` ^kib-demon-truce
  In the video: the symbiote plague infects demons too, forcing a hell-rider to burn the hive out of them and reluctantly free a chained demon king to stop a worse usurper — while the demon pockets a dollop of symbiote on his way home.
  For us: ties into `ZFighterDemonRealm` and `DemonLord`: during a blackout, black goo spills into the Nether and infects demons, opening a grim quest to cut a temporary truce with a demon lord (who secretly keeps a sample of symbiote afterward).
  Notes:

- [ ] **Conscripted Outlaw Squad ("Thunderbolts") and Waking the Deep-Sea Tide** `M` ^kib-desperate-allies
  In the video: desperate leaders turn to ugly allies — a crime boss press-ganging jailed crooks into a suicide mission (who fake their deaths with an illusionist to blackmail him), and Atlantis waking ancient deep-sea monsters ("the Black Tide") that are dangerous to put back to sleep afterward.
  For us: two crisis-only war-table options (`Council` / `JailQuests`): release and arm jailed outlaws for a dirty strike (with betrayal risk), or wake an abyssal sea-host from the deep ocean to break coastal Reef swarms — leaving you to calm or drive them back down once the sky clears.
  Notes:

- [ ] **Refugee Rescue at Sea and Living Shelter Trees** `S` ^kib-sea-rescue
  In the video: heroes sailing into the blackout answer a sinking ship's distress call, find captives locked below decks tapping Morse code, freeze the sea to steady the hull, banish the traffickers through a portal and give the refugees fast-growing potted trees for shelter on a sanctuary island.
  For us: a sea-crisis encounter during the blackout (a sinking ship swarmed by `ReefDrake`s with captives below decks to rescue and ferry to a haven) plus a reward **shelter sapling** that grows rapidly into a hollow living-tree refuge against storms.
  Notes:

## Already ours, so not listed

The Black Reef (`ReefWorld`), the Reef King (`ReefKing`), Black Reef Drakes (`ReefDrake`), the Living Blade (`LivingBlade`) and Xenophages (`Xenophage`). Symbiote meteor hives, the red hive boss, black/red/white strains, talking symbiotes, autonomous takeovers, wings, tendrils, goo walls, containment canisters and the white strain's pale cleanse burst (`WebHive`, `WebHiveBoss`, `WebSymbiote`, `WebSymbioteMind`, `WebSymbioteTalk`, `WebSymbioteVoice`, `WebSymbioteWings`, `WebTendrils`, `WebWall`, `WebSymbioteCanister`, `WebSymbioteCleanse`, `WebCarapace`, `WebAegis`). Symbiotes inhabiting mobs and undead behemoths, absorbing rival symbiotes, and reacting to loud bells, horns and explosions (`WebInhabit`, `WebBehemoth`, `WebAbsorb`, `WebServerLevelMixin`). Vampire courts and blood fever (`CastleCourts`, `BloodFever`, `BloodPage`), the Nether Demon Realm and Demon Lord (`ZFighterDemonRealm`, `DemonLord`), real jail cells and breakouts (`Breakouts`, `JailQuests`), Patron Colossi (`Colossi`), flying/space ships and pods (`ZFighterSpace`), dinosaurs and shapeshifting (`Dino`, `XenoForm`), Frost powers (`power/cryo`), and the cutscene engine (`Staging`, `TaleCutscenes`).

## Left out of this list

Marvel's characters, teams, realms and names (Knull, Eddie and Dylan Brock, Venom, Carnage, Scream, Toxin, Flash Thompson, Spider-Man, Gwen, Miles, Iron Man, Captain America, Thor, Silver Surfer, Doctor Strange, Black Panther/Wakanda, Blade, Namor, Valkyrie/Jane Foster, Black Knight, Black Cat, Ghost Rider/Mephisto, Kingpin/Thunderbolts, Deadpool, Conan, X-Men/Krakoa, Sentry, Alchemax, Ravencroft, New York) — ideas and mechanics only, built under our own names, looks and lore. Purely comedic or meta tie-in gags (infected Santa Claus and reindeer, Deadpool's fourth-wall/kaiju-butt jokes, Conan shoving Deadpool through jail bars, and the video's hot-sauce outro). Standalone tie-in arcs already covered by existing pack systems (Hulk/Joe Fixit's split-persona toy-store brawl, Reptile turning into dinosaurs — covered by `Dino` and `XenoForm`, Cloak & Dagger's personal romance, and Johnny/Sky's soulmate arc).
