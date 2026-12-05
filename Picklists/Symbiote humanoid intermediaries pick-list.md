---
type: picklist
source: Applying the remaining 33 ported symbiote intermediary models to infested humanoids (WebInhabit / WebHostBody / WebBehemoth / WebHive)
url: 
licence: Ported with author permission (Sev Champion / AiroSheanX64) · verdict: port
status: picked
created: 2026-12-04
tags: [inbox, picklist, symbiote, models, humanoids]
picked: 2026-12-04
---

# Symbiote humanoid intermediaries pick-list

All 36 ticked symbiote models are already ported into `Jaymo's Powers` (`SymbioteModelSpec`). **Guardian** (Black), **Predator** (Red), and **Ravok** (White) already serve as the default player intermediary Living Armor stage before our towering Big Suit (`WebHulk` / `WebSlender`), while **Symbiote Doggo**, **Cat**, and **Parrot** now trigger when a symbiote infests Wolves, Cats, and Parrots. This pick-list decides how the **remaining 33 ported intermediary bodies** are applied across infested humanoids (`WebInhabit`, `WebHostBody`, `WebBehemoth`, and `WebHive`)—tick the ones you want wired into world infestations and drop any custom host overrides in a row's `Notes:` box.

## Questions

### How should infested humanoids step between intermediary bodies and the Big Suit? ^hum-stage
**Andy's answer:** Start in intermediary, swell into Big Suit when enraged or low health ^escalate (note: the intermediary represents a powerful control and bond between the suit and user, while the big suit represents the full potential and unleashed animal the symbiote truly is, therefore it should takeover at low health still, but it also never appears on those who arent powerful enough to develop the bond)
Right now `WebHostBody` replaces any infested humanoid (villager, zombie, skeleton, illager, witch, piglin, or behemoth) straight with `WebHulk` / `WebSlender`.
- (*) **Intermediary by default; Behemoths & Hive Bosses use the Big Suit** ^inter-only
  Normal infested humanoids wear their assigned ported intermediary body; risen player Behemoths (`WebBehemoth`) and Hive Bosses (`WebHiveBoss`) still tower in the full Big Suit.
- ( ) **Start in intermediary, swell into Big Suit when enraged or low health** ^escalate
  Every infested humanoid begins in its ported intermediary body and swells into `WebHulk` / `WebSlender` once it hits frenzy / half health.
- ( ) **Keep Big Suit on vanilla hostiles; use intermediaries on special roles & hives only** ^selective
  Standard zombies/villagers keep `WebHulk` / `WebSlender`, and only matched special hosts (e.g. Piglins, Witches, Illagers, Knights, Gifted NPCs) wear these forms.

### What should pick which intermediary model an infested humanoid wears? ^hum-driver
**Andy's answer:** Hybrid: host species, role & biome first, falling back to strain pools ^hybrid (note: variants should not be chosen, the original 3 drop from meteors, and who they infest determines the mutation.)
We can match by the host's species/biome/role, by the symbiote's strain (Black / Red / White), or both.
- (*) **Hybrid: host species, role & biome first, falling back to strain pools** ^hybrid
  A Piglin gets Netherrack, a Drowned/Tideborn gets Thalasel, a Witch gets Biohazard/Febris, a Knight/Guard gets All-Black/Golden Knight, and generic hosts roll from their strain's pool.
- ( ) **Strain pools only (Black / Red / White random pools)** ^strain-pool
  Split ticked forms into Black, Red, and White pools so any infested humanoid picks a deterministic variant from its symbiote's strain.
- ( ) **Host species & biome only (ignore strain)** ^host-only
  The host's body/biome always determines the intermediary shape regardless of which strain infested it.

### Should players also auto-adapt into these forms, or keep them in Settings + infested humanoids? ^hum-player
**Andy's answer:** Also auto-adapt player intermediary by biome or heritage when on Auto ^player-adapt
Players can already pick any of the 36 forms manually in Symbiote Settings, with `Auto` defaulting to Guardian / Predator / Ravok.
- (*) **Keep player Auto as Guardian / Predator / Ravok; use the rest on infested humanoids (+ Settings)** ^settings-plus-mobs
  Cleanest distinction: your own Living Armor stays iconic Guardian/Predator/Ravok unless you override it in Settings, while infested NPCs & mobs bring the other 33 forms to life in the world.
- ( ) **Also auto-adapt player intermediary by biome or heritage when on Auto** ^player-adapt
  In `Auto`, entering the Nether shifts Black toward Netherrack, Deep Dark/End toward Voidborn, Ocean/Tideborn toward Thalasel, etc.

## Core Specialists & Strain Variants

### Tactical, knightly & bloom forms
- [x] **Agent → Armed raiders, Pillagers & soldiers** `S` ^hi-agent
  Tactical armored symbiote overlay; fits ranged/armed Pillagers, Kingdom soldiers, and future gunners.
  For us: `WebHostBody` matches Pillagers / armed soldiers / future troopers to `SymbioteModelSpec.AGENT`.
  Notes: only from the white and black symbiotes
- [x] **All-Black → Armored guards, Knights & Wither Skeletons** `S` ^hi-all-black
  Dark knightly living-plate armor; fits plate-wearing guards, dark knights, and Wither Skeletons.
  For us: `WebHostBody` matches armored humanoids / Wither Skeletons to `SymbioteModelSpec.ALL_BLACK`.
  Notes: only from black or red symbiotes
- [x] **Negative → White-strain infested Villagers & priests** `S` ^hi-negative
  Compact negative humanoid overlay; fits peaceful Villagers, healers, and scholars taken by the White (anti) strain.
  For us: `WebHostBody` matches White-strain villagers / calm humanoids to `SymbioteModelSpec.NEGATIVE`.
  Notes:
- [x] **Praetyr → Red-strain elite hunters & bloomed humanoids** `S` ^hi-praetyr
  Petal-blooming predator form; fits high-threat Red-strain humanoids during a Red Hunt (`WebRedHunt`).
  For us: `WebHostBody` swaps Red-strain hunters at peak frenzy or Hive elites to `SymbioteModelSpec.PRAETYR`.
  Notes: perfect

## Biome & Dimension Infested Humanoids

### Environmental mutations shaped by where the host lives
- [x] **Netherrack → Piglins, Piglin Brutes & Nether undead** `S` ^hi-netherrack
  Craggy lava-veined symbiote brute; natural fit for Nether humanoids.
  For us: `WebHostBody` matches `AbstractPiglin` and any humanoid infested in the Nether to `SymbioteModelSpec.NETHERRACK`.
  Notes:
- [x] **Biohazard → Toxic Caves & Swamp humanoids (Bogged, Witches, Swamp Zombies)** `S` ^hi-biohazard
  Acid-glowing mutated symbiote; fits Toxic Caves / swamp hosts.
  For us: `WebHostBody` matches Bogged, Swamp/Toxic Caves humanoids to `SymbioteModelSpec.BIOHAZARD`.
  Notes:
- [x] **Viridian → Jungle, Verdant World & Sylvan humanoids** `S` ^hi-viridian
  Verdant organic symbiote body; fits Jungle and Verdant-world / Sylvan humanoids.
  For us: `WebHostBody` matches Verdant World / Jungle / Sylvan humanoids to `SymbioteModelSpec.VIRIDIAN`.
  Notes:
- [x] **Eclipse → Night-infested Outlaws, Strays & cold-biome humanoids** `S` ^hi-eclipse
  Shadow-rimmed dark-and-light symbiote body; fits Strays, snowy/night raiders, and outlaws.
  For us: `WebHostBody` matches Strays / cold-biome or midnight-infested humanoids to `SymbioteModelSpec.ECLIPSE`.
  Notes:
- [x] **Voidborn → End, Deep Dark & Hollow-touched humanoids** `S` ^hi-voidborn
  Abyssal void-cracked symbiote; fits End / Deep Dark / sculk-cave humanoids.
  For us: `WebHostBody` matches End / Deep Dark humanoids to `SymbioteModelSpec.VOIDBORN`.
  Notes:
- [x] **Beithir → Cave & Swamp stalker humanoids** `S` ^hi-beithir
  Lanky serpentine/monstrous symbiote body; fits subterranean / marsh stalker hosts.
  For us: `WebHostBody` matches deep-cave Zombies/Skeletons or swamp stalkers to `SymbioteModelSpec.BEITHIR`.
  Notes:
- [x] **Febris → Witches & plague-marsh humanoids** `S` ^hi-febris
  Insectoid/blighted "Stinkfly" overlay; fits Witches and swamp-hut hosts.
  For us: `WebHostBody` matches `Witch` hosts to `SymbioteModelSpec.FEBRIS`.
  Notes:
- [x] **Thalasel → Drowned, Tideborn & coastal humanoids** `S` ^hi-thalasel
  Aquatic finned/deep-sea symbiote body; fits Drowned and Tideborn humanoids.
  For us: `WebHostBody` matches `Drowned` and Tideborn/ocean humanoids to `SymbioteModelSpec.THALASEL`.
  Notes:

## Heavy Brutes, Killers & Hive Elites

### Combat archetypes for hostile mobs and WebHive units
- [x] **Juggernaut → Vindicators, Piglin Brutes & heavy raiders** `S` ^hi-juggernaut
  Massive armored brute body; fits axe-swinging Vindicators, Brutes, and heavy melee foes.
  For us: `WebHostBody` matches `Vindicator` / `PiglinBrute` / heavy-armor humanoids to `SymbioteModelSpec.JUGGERNAUT`.
  Notes:
- [x] **Reaper → Skeletons, Wither Skeletons & Evokers** `S` ^hi-reaper
  Gaunt scythe-styled predator; fits skeletal and dark-caster humanoids.
  For us: `WebHostBody` matches `AbstractSkeleton` / `Evoker` to `SymbioteModelSpec.REAPER`.
  Notes:
- [x] **Cyanide → Red-strain toxic/cave killers** `S` ^hi-cyanide
  Venomous high-contrast predator; fits Red-strain hostile mobs underground or in swamps.
  For us: `WebHostBody` matches Red-strain cave/swamp humanoids to `SymbioteModelSpec.CYANIDE`.
  Notes:
- [x] **Nyctus → Nocturnal ambush Zombies & bandits** `S` ^hi-nyctus
  Dark shadowy stalker body; fits night-roaming Zombies and bandits.
  For us: `WebHostBody` matches night-surface `Zombie` / bandit hosts to `SymbioteModelSpec.NYCTUS`.
  Notes:
- [x] **Vharaxis → Hive Bosses, Raid Captains & top-tier Behemoths** `S` ^hi-vharaxis
  Towering "Apocalypse" predator body; fits Raid Captains (`PatrollingMonster` leaders) and `WebHive` champions.
  For us: `WebHostBody` matches raid captains / Hive elites to `SymbioteModelSpec.VHARAXIS`.
  Notes:
- [x] **Corpus → Husks & heavy undead Zombies** `S` ^hi-corpus
  Raw flesh-and-tendril "Corpus 3" symbiote; fits Husks and decayed undead hosts.
  For us: `WebHostBody` matches `Husk` / desert undead to `SymbioteModelSpec.CORPUS`.
  Notes:
- [x] **Hybrid → Black-strain Hive veterans & multi-weapon fighters** `S` ^hi-hybrid
  Merged multi-symbiote body; fits veteran `WebHive` defenders and tough Black-strain humanoids.
  For us: `WebHostBody` matches `WebHive`-spawned humanoids to `SymbioteModelSpec.HYBRID`.
  Notes:
- [x] **Maul → Savage Red-strain melee bandits & Pillagers** `S` ^hi-maul
  Aggressive brawler symbiote; fits savage Red-strain melee humanoids.
  For us: `WebHostBody` adds `SymbioteModelSpec.MAUL` to the Red-strain melee humanoid pool.
  Notes:

## Royals, Knights, Blades & Unique Hosts

### Kingdom folk, gifted NPCs, casters, and rare silhouettes
- [x] **Prince → Kingdom rulers, Nobles & Evokers** `S` ^hi-prince
  Crowned "Royal Symbiote" body; fits infested realm nobles, lords, or Evokers.
  For us: `WebHostBody` matches Evokers and Kingdom rulers/nobles to `SymbioteModelSpec.PRINCE`.
  Notes:
- [x] **Golden Knight → Paladins, Crowned Sun guards & gold-armored Piglins** `S` ^hi-golden-knight
  Gilded living armor overlay; fits gold-armored humanoids and Sun/Paladin guards.
  For us: `WebHostBody` matches gold-armored humanoids & Sun-faith guards to `SymbioteModelSpec.GOLDEN_KNIGHT`.
  Notes:
- [x] **Vaelthorn → Blossom / Forest & thorn-armored humanoids** `S` ^hi-vaelthorn
  Thorned living-armor overlay with custom spear/blade models; fits forest & Blossom realm hosts.
  For us: `WebHostBody` matches forest/Blossom humanoids to `SymbioteModelSpec.VAELTHORN`.
  Notes:
- [x] **Veyl → Wandering Traders & Blossom / Ronin wanderers** `S` ^hi-veyl
  "Bamboo Hatted Veyl" form; unmistakable silhouette for Wandering Traders and eastern/Blossom wanderers.
  For us: `WebHostBody` matches `WanderingTrader` and Blossom travellers to `SymbioteModelSpec.VEYL`.
  Notes:
- [x] **Maeve → Slender dark-royal female Villagers & mages** `S` ^hi-maeve
  Sleek royal symbiote body; fits infested villagers and dark-attuned folk.
  For us: `WebHostBody` adds `SymbioteModelSpec.MAEVE` to the Black-strain villager/NPC pool.
  Notes:
- [x] **Mirra → Slender pale/crystal-royal Villagers & scouts** `S` ^hi-mirra
  Luminous royal body; fits infested villagers and scouts (pairs naturally with White or Black strains).
  For us: `WebHostBody` adds `SymbioteModelSpec.MIRRA` to the White/villager NPC pool.
  Notes:
- [x] **Nexus → Wizards, Court Mages & mana-attuned humanoids** `S` ^hi-nexus
  Arcane-lined symbiote overlay; fits Wizards, Illusioners, and mana-attuned NPCs.
  For us: `WebHostBody` matches Illusioners / Wizards / arcane Gifted NPCs to `SymbioteModelSpec.NEXUS`.
  Notes:
- [x] **Plasma → Future Los Perrito humanoids & energy-weapon hosts** `S` ^hi-plasma
  High-energy glowing symbiote body; fits Frostborn troopers, future echoes, and energy-tech humanoids.
  For us: `WebHostBody` matches future-era humanoids to `SymbioteModelSpec.PLASMA`.
  Notes:
- [x] **Orryx → Heavy White-strain defenders & armored villagers** `S` ^hi-orryx
  Broad negative-colored brute; fits heavy hosts taken by the White (anti) strain.
  For us: `WebHostBody` adds `SymbioteModelSpec.ORRYX` to the White-strain heavy humanoid pool.
  Notes:
- [x] **Vespera → Agile White-strain scouts & night guards** `S` ^hi-vespera
  Lean negative-colored stalker; fits agile hosts taken by the White (anti) strain.
  For us: `WebHostBody` adds `SymbioteModelSpec.VESPERA` to the White-strain agile humanoid pool.
  Notes:
- [x] **Faesaral Small → Small / Baby humanoids (Baby Zombies, compact scouts)** `S` ^hi-faesaral-small
  Slim compact symbiote overlay; fits baby zombies and smaller humanoid builds cleanly.
  For us: `WebHostBody` matches baby/small humanoids (`isBaby()`) to `SymbioteModelSpec.FAESARAL_SMALL`.
  Notes:
- [x] **Hyperion → High-tier Gifted / Ascended NPCs** `S` ^hi-hyperion
  Sleek radiant-trimmed overlay; fits powerful Gifted NPCs (Z Fighters, Elementals, Ascended).
  For us: `WebHostBody` matches high-power Gifted NPCs to `SymbioteModelSpec.HYPERION`.
  Notes:
- [x] **Luxumbra → Dawn / Darktide & clash-strain Gifted NPCs** `S` ^hi-luxumbra
  Light-and-shadow symbiote overlay with lance-shot weapon model; fits Dawn/Darktide Gifted NPCs or rare hybrid infestations.
  For us: `WebHostBody` matches Dawn/Darktide Gifted NPCs to `SymbioteModelSpec.LUXUMBRA`.
  Notes:
