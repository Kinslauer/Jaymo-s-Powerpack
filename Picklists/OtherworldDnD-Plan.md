# Otherworld DnD and the last Mohknee rows: the plan (2026-12-05)

Andy picked 25 of 26 rows of the Otherworld DnD list (page https://claude.ai/artifact/SE9xkToksGCEcg8QdaZ71U, db
`picks/andy`; source list `Picklists/Otherworld DnD pick-list.md`) and all 6 Mohknee ore rows (page
https://claude.ai/artifact/CjXqdj6R6FZfGXun7NyLbS). Four of the Mohknee rows shipped in #2418; this plan covers the two
that didn't, and every Otherworld row that isn't already ours or on hold. Decisions: `Decisions.md`, 2026-12-05.

Licences: Ice and Fire code LGPL-3.0 (its art's licence **not checked**: open the jar's licence files before reusing any
model or texture); JustLeveling Fork Apache-2.0; Otherworld Apotheosis MIT; Tectonic MIT; Oh The Biomes We've Gone and
Otherworld Origins All Rights Reserved: **ideas only**, our own code, names and art. Lore first: each patch places what it
adds in `Lore.md` before building.

## Andy's rulings (2026-12-05)
1. **Tectonic: ore depth bands only**, as our own datapack. Its terrain (tw-terrain) is **not built**: the 2026-11-24
   trial put our continent shape off and Mohknee didn't generate (#2138 reverted it).
2. **Grand Capitals and Integrated Villages are ports, on hold** ("I have / will get permission"): lc-capitals,
   lc-heroes, iv-integrate, iv-growth and iv-defense wait for the mod files and written permission from each author.
   Nobody builds our own versions of them meanwhile.
3. **No new heritages and no new classes** (oo-races note: "put their applicable bonuses on ours, so our system fleshes
   out"; oo-classes: "same"). Fifth-edition traits and features go onto what we have.
4. **Magic schools go on the tree** (jl-magic: "put them on the tree"). How exactly is question Q4 below.
5. Already ours, not built (Andy's notes, checked in the codemap): JustLeveling titles (`DeedTitles`) and item
   requirements (`GearDemands`), Apotheosis salvage (`GearSalvage`) and world tiers (`WorldTiers`).

## What we already have (checked 2026-12-05 against origin/master)
- **Dragons** (`kingdoms/.../dragons/`): fire (Notus, Ignivorus), frost (Boreas, Atroxiia), lightning/storm (Eurus,
  Raevyx), acid (Zephyrus, Varasuchus), stone (Stegonaut), Aetherion, Aeolus, wyverns; riding and taming (`WindDragon`
  is an AbstractHorse with bonds); hatchlings that grow on meat (`DragonEggs`, eggs only from Aeolus); nests with a hoard
  chest and **never eggs** (`DragonNests`, approved lore "Dragon nests"); domains (`DragonDomains`); realm dragons;
  dragon bone tools and hide shields (lore "What the great ones leave"). So **if-species is already ours** in substance:
  every Ice and Fire breath (fire, ice, lightning) exists, with taming and mounts.
- **Progression**: pillars with their own experience (`Skills`: Survival, Stealth, Strength), attributes bought with
  levels (`Stats`: Might, Agility, Finesse, Endurance, Grit, Wits, Presence, Arcana, 0-100, capped by world tier), class
  trees (`ClassTrees`), 20 feats (`Feats`), subclasses (`Paths`), cantrips (`Cantrips`), Mage schools fire, arcane,
  warding and mending (`Classes.PlayerClass.MAGE`), the healing school (`Restoration`).
- **Gear**: found-gear quality, airy or fiery only, grades 1-3 (`FoundQuality`); a reforge for Artificers only
  (`Artificers`, `ArtificerTree` Keen Eye).
- **Heritages** (`Heritage`): 23, each with two attributes and its own gifts; darkvision for some (`Darkvision`).
- **Classes** (`Classes`): Thief, Warlord, Mage, Brute, Marksman, Sorcerer, Rider, Cleric, Druid, Monk, Paladin, Ranger,
  Hunter, Warlock, Tinkerer, Artificer. No Bard (question Q3).

## Patches (one PR each; ids are the page rows)
Run two at a time, never two that edit the same files: 3 then 4 (both `FoundQuality`); 9, 10 and 11 one after another
(`Heritage`, `Classes`, `Feats` and the trees).

### otherworld-1: Mohknee shields and riveted hide (mk-shields, mk-hide)
- **Tribal shield**: a shield with a red iron rim (a `red_iron` shield item, crafted from planks, hide and a red iron
  ingot), shield numbers of a vanilla shield plus a little more durability. Mohknee camp raiders carry it (one in three,
  `Camps`/`Barbarians` loadout beside the red iron axe), and the chief always.
- **Riveted hide coat**: a hide armour set (cap, coat, leggings, boots) with red iron rivets, between leather and chain;
  each tribe's ochre marks drawn on it as on its banners. Mohknee barbarians wear it in place of the plain leather
  jerkin (`Barbarians` dress line 263 today gives leather).
- Lore is already written: the (new) paragraph after "Red ironstone and the hill tribes" ("broad axe heads, shield rims
  and the rivets of their hide coats"). Art: vanilla style, `tools/gen_red_ironstone.py`'s palette.

### otherworld-2: Ore depth bands (tw-ore)
- Our own datapack override of vanilla's ore placements: each ore gets one depth band where it is common and thins out
  above and below (iron mid-depth and mountains, copper shallow, gold deep, redstone and diamond deepest, lapis
  middle-deep). Numbers set against **our** sea level and continents, not Tectonic's.
- Before building: read `Ores`, `StoneOres`, `OreVeinFeature`, `OreTells` (Powers) and `RedIronstone` (Kingdoms) so the
  bands don't fight their placements. New worlds only.
- Lore: a line under "The shape of the world" on where each metal lies, as miners tell it.

### otherworld-3: Affixes on found gear (oa-affix)
- `FoundQuality` grows from two qualities to a pool of affixes (harder blows, quicker swing, reach, armour, fire, frost,
  fall, knockback resistance, mining speed, lifesteal on hit, and the old airy and fiery), each with a rarity: common,
  uncommon, rare, epic, legendary. Rarer rolls get more affixes (1 to 4) and bigger numbers. The world tier and the
  region set the odds (Aether still leans airy, Nether fiery). Shown in the lore lines and the item name's colour.
- Old items keep their quality and read as one affix.
- Lore: a (new) paragraph on why found gear is better than smith-made (old makers, worked in the old age).

### otherworld-4: The reforge bench for everyone (oa-reforge)
- Any realm smith (where `GearSalvage` works) reforges: pay an ingot of the gear's metal and silver, reroll its affixes.
  Lock one affix for a dearer reforge. The Artificer's own reforge stays, still a grade higher with Keen Eye.
- Lore: the same paragraph as patch 3 (smiths can stir an old piece's virtues, not make them).

### otherworld-5: Dragon scale armour (if-gear)
- Four scale sets, one per breath family, matching the bones already in the lore: ember (fire), rime (frost), venom
  (acid) and storm (lightning and stone). Scales drop from slain wild dragons. Diamond-tier armour, each set with its
  breath's resistance (ember scales don't burn, lore "Dragon hide does not burn"), and a full set shrugs off its own
  breath. Weapons stay the existing dragon bone tools.
- Lore: one (new) line added to "What the great ones leave" for scales.

### otherworld-6: Dragon lairs and eggs (if-lairs, if-eggs) — Q1: eggs are laid in the lair
- An underground lair with a hoard and an adult dragon as its boss. Whether it holds eggs is Q1, because approved lore
  says nests never hold eggs ("a dragon doesn't lay where it hunts").

### otherworld-7: Attributes that grow with use (jl-skill)
- Each attribute gets its own practice experience, earned by its own work (Might: blows; Agility: sprinting and
  jumping; Finesse: clean hits and head shots; Endurance: travel and carrying; Grit: blows taken; Wits: learning
  anything), giving a free attribute point now and then on top of the points from levels. Every 25 in an attribute
  unlocks a small passive (JustLeveling's milestone unlocks, our own list). Shown on the K screen's Attributes tab.
- Still capped by the world tier (`Stats.TIER_CAP`).

### otherworld-8: Magic schools on the tree (jl-magic) — Q4: four new schools on the Mage tree, own spell points; Q3: Bard features on the Warlord tree

### otherworld-9: Feats from the fifth-edition list (oo-feats)
- Add the feats we lack that work in Minecraft: Great Weapon Master, Sharpshooter, Polearm Master, War Caster,
  Resilient, Durable, Athlete, Grappler, Heavy Armor Master, Defensive Duelist, Dual Wielder, Savage Attacker, Tavern
  Brawler, Keen Mind, Elemental Adept, Spell Sniper, Magic Initiate, Ritual Caster. Each lives with the system it changes
  (`FeatsBody`, `FeatsFight`, `FeatsTrade`). Any that can't be built in our game is named in the PR, not dropped silently.

### otherworld-10: Fifth-edition traits on our heritages (oo-races)
- Map each race's traits to the heritage it fits, adding only what that heritage lacks: dwarf to Stoneborn (poison
  resistance, no slowdown in heavy armour), elf to Sylvan (resists charms, needs less sleep, keen senses), halfling to
  Heartlander (a lucky second chance, brave against fear), tiefling to Emberborn (fire resistance), dragonborn to
  Dragonblood (a breath and a resistance), half-orc to Orc (once a day falls to one heart instead of dying; savage
  crits), gnome to Earthling (resists magic of the mind), human to Heartlander (a little of everything). Check each
  heritage's existing gifts in `Heritage` first; no new heritages.

### otherworld-11: Fifth-edition features on our classes (oo-classes)
- Fighter's Second Wind, Action Surge and Indomitable to the Warlord; Rogue's Sneak Attack, Cunning Action, Uncanny
  Dodge and Evasion to the Thief; Barbarian's Reckless Attack and Danger Sense to the Brute; Wizard's Arcane Recovery to
  the Mage; Cleric's Channel Divinity and Turn Undead to the Cleric; Paladin's Divine Smite and Aura of Protection to the
  Paladin; Warlock's invocations to the Warlock; and so on for Ranger, Druid, Monk and Artificer, each on its class tree
  (`ClassTrees`). Check each class's kit first (the Monk already catches arrows, the Paladin already lays on hands); add
  only what's missing. Bard: Q3.

### otherworld-12: Fantasy biome families (otb-biomes, otb-mobs, otb-structures) — Q2: Volcanic and Savage
- Ideas only (ARR). Each family its own biome or two (`Lands` is the pattern), its own mobs following the three rules
  for living things (sympathy, feedback loops, stewardship), and its own structures and loot.

## Questions (on the questions page, https://claude.ai/artifact/TmLmimuePhzf3GtKL4yLsm)
**Answered 2026-12-05: Andy took every suggestion below** (eggs in the lair, Volcanic and Savage, Bard to the Warlord, four new schools on the Mage tree), and kept all nine ready patches.
- **Q1 Dragon eggs**: nests never hold eggs. Suggested: the lair is where a dragon lays, deep and far from where it
  hunts, so the lair holds the clutch and the nest stays a hoard.
- **Q2 Biome families**: which of Ethereal, Savage, Frostbite, Volcanic. Suggested: Volcanic and Savage (Ethereal's
  floating islands overlap the Aether, Frostbite overlaps the frozen peaks).
- **Q3 Bard**: no Bard class. Suggested: its inspiration and songs go to the Warlord's tree.
- **Q4 Magic schools**: suggested: the Mage's tree gets the four schools it lacks (conjuration, divination,
  enchantment, illusion) beside fire, arcane, warding and mending, each with its own spell points.

## Not built
- tw-terrain (ruling 1), tw-datapack (not picked), the five Grand Capitals and Integrated Villages rows (on hold,
  ruling 2), if-species (already ours, see above), and the four "already ours" rows (ruling 5).

## Confirmed / assumed / not checked
- **Confirmed** in the codemap and on origin/master: every class named under "What we already have"; the lore lines
  quoted (Lore.md "Dragon nests", "What the great ones leave", the Mohknee (new) paragraph); #2418's change note
  (no shield, the band's hide jerkin is leather).
- **Assumed**: that each fifth-edition trait or feature listed isn't already in our heritages or classes. Patches 9-11
  check that first.
- **Not checked**: Ice and Fire's art licence; how the ore bands sit with Powers' ore systems (patch 2 reads them
  first); nothing here has been run in game.

## 2026-12-09 update
Built: all 12 patches merged 2026-12-06 (#2801-#2811, #2816-#2818, #2827, #2828, #2831).
