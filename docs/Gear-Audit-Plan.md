# Weapons and armour audit (2026-11-29)

## Picking this up
- **Andy's picks page**: https://claude.ai/artifact/1tN2wT1UuYF7eUcmv5Dgwt (private to Andy). It has the 15 decisions
  below, and every modded weapon and armour piece (1,013) with how it's got, a Keep or Change tick and a note.
- **Where the picks are kept**: the page's database (read it with `ArtifactData`, `list` of collection `picks`):
  - `picks/andy` holds the decisions: `picks` (question id to answer) and `notes`.
  - `picks/items` holds the item ticks: `verdicts` (item id to `keep` or `change`) and `notes`.
- **As of 2026-11-29**, 10 of 15 decisions were picked, all the suggested option: netherite smithed from iron, steel
  plate hammered, Armory and RPG metal sets hammered, brigandine hammered, silver sword, hidden blade and WeaponMod
  guns forged, wooden bows in the grid and iron ones forged, and the Archers heavy crossbow switched off. Andy's note on
  netherite: the knowledge was lost with the old Warriorborn smiths, who reinforced steel weapons with netherite, so
  players can make them again once they learn how. Still open: round shields, gold, Bloomreaver, the Smithing.md line
  and the diamond ideas. No item ticks had been made yet.
- **Next**: read both documents, then build what's picked, one patch per system (`big-patch-tracks`). The netherite
  lore wants a Lore.md `(new)` paragraph and a knowledge gate (`new-gameplay`).
- **The item list** is `docs/gear-audit-items.json`; the scripts that built it are in `tools/gear_audit/`.

Andy: "audit all weapons and armor, making sure they have realistic acquisition methods and recipes, for example i
still want diamonds to be valuable despite its armor and tool removal."

Nothing here is built yet. Each finding says what is wrong, where, and what could be done; the picks are Andy's.

## How it was checked
- Every weapon- or armour-shaped item id in Powers (2251 items), Kingdoms (1107) and Kitchen (618): 620 candidates by
  name, matched against every recipe in the three mods' data (3480 files) and against the Java code that makes or hands
  them out (`WeaponParts`, `ToolBuilds`, `ArmourForging`, `FrontierForging`, `HeraldryForging`, `NoDiamondGear`,
  `Uncraftable`, `BigVeins`).
- The recipe data of the other mods' jars that add weapons and armour: Archers, Rogues & Warriors, Wizards (RPG
  Series) and Balkon's WeaponMod, from the Modrinth versions pinned in `build.gradle`. Weapon Master's jar has no
  recipes.
- Vanilla's own recipes: only the ones our data overrides were read (`src/main/resources/data/minecraft/recipe`).

## How gear is got today (what works)
| Tier | Weapons | Armour |
|---|---|---|
| Stone / flint / bone | Knapped heads, Part Builder heads, flint daggers and spears in the grid | Hides, bone, leather sets in the grid |
| Copper, iron, gold | Heads cast or hammered, put together at the Tool Station (`WeaponParts`; grid recipes dropped by `Uncraftable`) | Hammered at the Smithing Anvil, 5/8/7/4 ingots (`ArmourForging`); Kingdoms' mail and plate pieces (`HeraldryForging`) and the Frontier sets from a schematic (`FrontierForging`) |
| Steel / folded steel | Tinkers tools in steel (netherite-tier); katana and ninjato blades from folded steel only | Steel plate (Kingdoms), the blackened Templar and Ranger, the ashen Hedge garb |
| Diamond | Off: no recipes, and `NoDiamondGear` turns any that loot or trades hand out into iron (steel plate for armour) | Off, same way |
| Netherite | See finding 1 | Smithing table over steel plate |
| Found only | Kings', patrons', Banes' and the old age's heads; relics | Juggernaut, Despot, Primalist, Foxshade (worn and dropped by their people) |

The found-only gear is in good shape: each piece has a named wearer, a place and a way to take it.

## Findings

### 1. Netherite weapons and tools have no working route (dead recipes)
Every netherite weapon's smithing recipe takes the diamond one, and diamond weapons can't be made or found any more:
- Armory: 17 `netherite_*_smithing` recipes take `jaymospowers:diamond_*` (`tools/armory_assets.py`, the `else` branch).
- Vanilla: netherite sword, axe, pickaxe, shovel, hoe and spear still smith from the diamond ones (vanilla data, not
  overridden).
- WeaponMod: its 9 netherite weapons smith from the diamond ones; `musketbayonet.netherite` needs `knife.netherite`.
- Rogues & Warriors: 4 netherite weapons from the diamond ones; Archers: the netherite spear from the diamond spear.

So netherite weapons come only from mobs and relics (Kingdoms `Relics`, `QuestFoes`, `Banes` and so on), while JEI still
shows the smithing recipes. `docs/FantasyArmor-Plan.md` patch 1 meant "netherite tools are made from steel ones" and
that part was never built. Only `netherite_forge_hammer` (from the steel one) and the netherite shield work.

Options:
- (a) Give the Armory, vanilla, WeaponMod and RPG netherite weapons a smithing recipe from their **iron** kin plus the
  upgrade template and a netherite ingot. This is the plainest fix, and the iron weapon is the one players actually
  forge.
- (b) Keep netherite weapons for relics only, and switch the dead recipes off so JEI stops showing them.
- For Tinkers tools there's already a route: steel parts with the Netherite modifier.

### 2. Steel plate armour is made in the crafting grid
`jaymoskingdoms:steel_plate_*` are shaped grid recipes (steel ingots and straps, or leather). Iron, gold and copper
armour can only be hammered at the anvil, so the best non-netherite armour skips the forge, the grades, the maker's mark
and the blueprint cap. The steel Frontier looks are already hammered with steel ingots and a steel hammer on an iron
anvil.
Fix: add steel plate to `ArmourForging` (steel needs the iron anvil and the steel hammer, as `SmithTiers` already
requires) and switch the grid recipes off.

### 3. Other metal armour still made in the grid
These take ingots in the grid and skip the anvil, against the rule that armour is hammered:
- Armory sets (`kingdoms/tools/gen_armory.py`): Ronin (iron and string), Paladin (iron and gold), Gladiator (copper and
  leather).
- Rogues & Warriors: Warrior armour (iron ingots and leather), Assassin armour (gold ingots, rabbit hide, ink),
  Berserker (chain and netherite scrap).
- Archers: Archer armour (iron chain and leather).
- Kingdoms' `brigandine_coat` (iron ingot and nuggets, shapeless).

Fix: hammer the Ronin, Paladin, Gladiator and Warrior pieces (ingots as their grid recipes take now) and switch their
grid recipes off. Leave the cloth, leather and hide ones (the robes, the Rogue armour, the Ranger armour, Kingdoms'
hoods) in the grid; they're sewn, not smithed.

### 4. Metal weapons still made in the grid
These are against "all weapons should be forged":
- `jaymoskingdoms:silver_sword` (silver ingots and a stick). It's also in the silver skeletons' and the Stormborn tomb's
  loot.
- Armory `iron_round_shield` and `golden_round_shield`, kept on purpose ("round shields stay craftable, like iron
  armour"). That reason is out of date now that iron armour is hammered.
- `jaymoskingdoms:hidden_blade` (iron ingot, nugget, leather, string).
- `telescoping_staff` (iron and a stick, Z-Fighter).
- WeaponMod's guns and their parts: musket, blunderbuss, flintlock, mortar and cannon (iron parts, gun-stock), and its
  crossbow. Kingdoms' own early guns (handgonne, arquebus) are forged at the Tool Station, so WeaponMod's are the odd
  ones out. They are tier-gated in sight (`tags/item/guns.json`) but can still be made.
- Archers: rapid crossbow and mechanic shortbow (iron and redstone), heavy crossbow and royal longbow (both take a
  diamond). Powers has its own forged `heavy_crossbow` (`WarArms`), so there are two heavy crossbows.

Fix: add silver as a weapon metal (or forge the silver sword alone, like `SINGLE`), and give the WeaponMod gun parts
and the hidden blade forged parts. Andy to say whether wooden bows and crossbows stay in the grid; bowyery isn't
smithing.

### 5. One recipe needs a diamond sword
`jaymoskingdoms:bloomreaver` (the Myceliarch's blade) is shapeless with `minecraft:diamond_sword`, which can't be made or
found any more (`NoDiamondGear` turns found ones into iron). Swap it for an iron or steel blade, or for a diamond (which
also makes it a diamond use).

### 6. Gold gear
The ruling list (`docs/AI-HANDBOOK.md` section 7) says "Gold and diamond gear off", but gold armour is hammered
(`ArmourForging`), gold heads cast into golden Armory, WeaponMod and RPG weapons, and the golden round shield, Paladin
and Assassin sets take gold. Andy to say whether "gold gear off" still holds. If it does, gold leaves `ArmourForging`
and `WeaponParts.Metal`. If not, the ruling needs rewording.

### 7. Small things
- `docs/Smithing.md` says "No steel armour exists in the pack yet": out of date (steel plate, the steel Frontier looks).
- The 13 Armory `diamond_*` weapons and the diamond round shield are still registered and have models. Nothing makes
  them; they're kept so pieces already in a world keep working (as `NoDiamondGear` says).

## Diamonds: keeping them valuable

### Supply today
Diamond ore is never laid (`BigVeins`). Diamonds come from:
- Old Overworld chests: 8% for one, a little over 3% for a second, **on top of** vanilla's own diamonds in those
  tables (buried treasure, temples, mansions and so on).
- Nether chests: 25% for one, then 10% and 4% more.
- A long list of Kingdoms and Powers rewards, each in code: `TreasureWrecks` (1-3), `RoamingCaravans` (1-2),
  `OgreHolds` (1-2), `Necropolis` (2-4), `Captives` (a kin reward), `VigilanteTrials` (8), `OrcBuildings` (1-3, one in
  three), `SpiderKinds` (3%), `Gnome`, `ClockworkGolem`, `HeadlessRider`, `PatronWrath` (Anvil-Father, one in eight),
  `Moons`, Z-Fighter planets, pods and wishes (32).

Vanilla's chest diamonds still stack with ours, and there are a dozen fixed rewards on top. So diamonds are rare, not
"impossibly rare". Nobody has measured how many turn up per hour of play.

### Uses today
| Use | Where | Repeats? |
|---|---|---|
| Tinkers Diamond modifier: durability, +0.5 attack, lifts the tool's tier | `tinkering/Modifier` | Once per tool |
| Gem sockets (cut diamond: armour toughness) | `Sockets-Plan.md` | Once per socket |
| Sora's Dagger, diamond stage (2 diamonds) | `ToolStationMenu` | Once |
| Kitchen's Diamond Knife (Tool Station), then netherite | `ToolBuilds` | Per knife |
| Diamond wand, diamond dust (spell parts) | Kingdoms recipes, `SpellParts` | Per wand or spell |
| Royal longbow, Archers' heavy crossbow | Archers | Per bow |
| Swiftfoot ring, Hero's Blade | Powers baubles, Z-Fighter | Once |
| Enchanting table, jukebox | Vanilla | Once |
| Town golem, Keeping Cells buy, coin value 8000 (emerald 1000) | Kingdoms `TownGolem`, `KeepingCells`, `Economy` | Sold |

Every use is small and happens once. With the 24 diamonds of a diamond armour set gone, nothing keeps drawing them
down, so a player who has done the one-time uses has nothing left to spend them on but selling.

### Ideas to keep diamonds wanted (Andy to pick)
- **Temper-stone** (FantasyArmor-Plan patch 2, never built): a diamond, amethyst and glow ink at the Tool Forge, used
  to turn finished steel plate into a set's piece. It's a diamond use that comes back with every set.
- **Diamond grit**: diamond dust as the abrasive that hones a Masterwork edge or polishes a head past Expert at the
  grindstone, used up each time. That gives smiths a steady reason to buy diamonds, and it's what diamond is really
  used for.
- **Diamond-tipped tools**: a diamond set into a saw, drill or pick head (the Kitchen knife already works this way),
  faster on stone and hard ore. It's an edge, not a diamond tool, so the ruling holds.
- **Royal and church demand**: kings' regalia, crowns and holy relics in Kingdoms want diamonds (quest boards, royal
  commissions), so the gem stays a trade good worth carrying between realms.
- **Trim down supply**: drop vanilla's own chest diamonds where `BigVeins` adds ours, so ours are the only ones.

## Decisions for Andy
1. Netherite weapons: (a) smith from iron kin, or (b) relics only, with the dead recipes switched off?
2. Steel plate and the Ronin, Paladin, Gladiator and Warrior sets: hammered only, grid recipes off?
3. Silver sword, hidden blade, WeaponMod guns: forged only? Bows and crossbows: grid or forge?
4. Gold gear: is "gold gear off" still a ruling?
5. Which diamond ideas, if any?
6. Bloomreaver: iron sword, steel blade, or a diamond in place of the diamond sword?

## Not checked
- Vanilla recipes other than the ones we override, and other pack mods' recipes past the four named above (Traveler's
  Tool Belt, Grindstone Sharper Tools, Pantry and the rest add no weapons or armour by name, but their jars weren't
  opened).
- The game wasn't run, so JEI, loot rolls and trades weren't seen in play. Recipe ids that `Uncraftable` drops were
  matched by reading its code, not by a running recipe map.
- How often diamonds actually drop per hour of play.
- The Aether's gear (zanite, gravitite, arkenium and so on) is grid-crafted as the Aether always was. It sits at
  Borderlands tier and wasn't held to the anvil rule here.
