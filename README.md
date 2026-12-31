# Jaymo's Powerpack

A Minecraft 26.3 Fabric modpack: four mods written here, a shelf of other people's mods ported to 26.3, and the build
that puts them together with the rest of the pack.

## Map of the code

| Mod | Folder | What it holds | Starts at |
|---|---|---|---|
| **Jaymo's Powers** (`jaymospowers`) | `src/` | The superpowers, the fighting, wounds, the Aether and other worlds, and the pack's own tinkering | `com.jaymospowers.JaymosPowers` |
| **Jaymo's Kingdoms** (`jaymoskingdoms`) | `kingdoms/` | Realms, towns and their people, quests, classes and magic, creatures, ships, disasters | `com.jaymoskingdoms.JaymosKingdoms` |
| **Jaymo's Kitchen** (`jaymoskitchen`) | `kitchen/` | Cooking, corpses and butchering, body heat and seasons, mills, carts, ragdolls, snow | `com.jaymoskitchen.JaymosKitchen` |
| **Jaymo's Tinkering** (`jaymostinkering`) | `tinkering/` | Tinkers' Construct and its library Mantle, ported to Fabric | `com.jaymostinkering.JaymosTinkering` |

Each is its own Gradle project with the same shape: `src/main` runs on both sides, `src/client` is drawing, screens and
keys, `src/gametest` is the game tests. The root build is Powers' own, and it also builds the other mods and packs the
modpack.

### How they talk to each other

```mermaid
flowchart LR
    Powers["Jaymo's Powers<br/>src/"]
    Kingdoms["Jaymo's Kingdoms<br/>kingdoms/"]
    Kitchen["Jaymo's Kitchen<br/>kitchen/"]
    Tinkering["Jaymo's Tinkering<br/>tinkering/"]
    Ports["Ported mods<br/>ports/"]
    Pack["The modpack<br/>build.gradle"]
    Powers -->|needs| Tinkering
    Powers -->|needs| Kitchen
    Powers <-.->|by name| Kingdoms
    Kingdoms <-.->|by name| Kitchen
    Kitchen -.->|by name| Powers
    Powers --> Pack
    Kingdoms --> Pack
    Kitchen --> Pack
    Tinkering --> Pack
    Ports --> Pack
```

- **Needs** (solid): Powers is compiled against Tinkering and Kitchen, and won't start without them. Tinkering knows
  nothing of the other three.
- **By name** (dotted): Kingdoms is never compiled against the others, nor they against it. Each looks the other's classes
  and methods up as text while the game runs. The main bridges are `compat/KingdomsCompat` in Powers, `PowersCompat` and
  `KitchenCompat` in Kingdoms and `KingdomsMoney` in Kitchen, but many classes also hold a lookup of their own.
- They also leave each other notes in Fabric's object share (keys such as `jaymos:downed`), scoreboard tags on entities
  (`jaymospowers_downed`), and item and block ids and tags.

**Before you rename or move a class, or change a public method, search all four mods for its name in quotes.** A by-name
link that breaks doesn't fail the build: the feature just quietly stops.

### Where to look in each mod

**Powers**, in `src/main/java/com/jaymospowers/` (its client half in `src/client/java/com/jaymospowers/client/`):

- `power/`: one folder per power (`wind`, `gravity`, `web`, `chrono`, `arsenal`, `zfighter`, `xenoform`, `nanite`,
  `darktide`, `smoke`, `cryo`, `resonance`, `ember`)
- `core/`: what every power shares, with `core/wounds/` for injuries and going down
- `fight/`: the melee fighting; `armory/`: the weapons; `rig/`: the powered suit; `baubles/` and `wreaths/`: things worn
- `aether/`, `alchemy/`, `fishing/`, `freerun/`: a system each; `tinkering/`: what the pack adds on top of Jaymo's Tinkering

**Kingdoms**, in `kingdoms/src/main/java/com/jaymoskingdoms/`:

- Most of the realm, town, people, quest, class and magic code sits directly in this folder. Find a class by subject
  through `docs/codemap/kingdoms.md`.
- `sailing/`, `seas/`, `whaling/`: ships and the sea; `equestrian/`: horses; `disasters/`: storms, quakes and tornadoes
- `dragons/`, `monsters/`, `beasts/`, `creatures/`, `wild/`, `graveyard/`: things that live, hunt or walk again
- `spirits/`: mana spirits; `forms/`: weapon forms; `soulslike/`: bosses and their arms; `films/`: acted scenes

**Kitchen**, in `kitchen/src/main/java/com/jaymoskitchen/`:

- `cooking/`, `delight/`, `brewing/`, `wok/`: food; `farm/`, `season/`, `climate/`: growing it and the weather
- `corpse/`, `butchery/`, `ragdoll/`: bodies; `mill/`, `horse/`: machines, carts and horse gear; `snow/`: snow play
- `pw/`: Powers' freerunning, copied so that Kitchen works without Powers

**Tinkering**, in `tinkering/src/main/java/`:

- `slimeknights/mantle/`: the library; `slimeknights/tconstruct/`: tools, smeltery, tables and slime islands
- `com/jaymostinkering/neo/`: small stand-ins for the NeoForge classes the originals use

**Ported mods**, in `ports/`: other authors' mods brought to 26.3, or notes on code taken into ours. Each folder's
`PORT.md` says whose it is, its licence and what changed.

### Before you change something

- `AGENTS.md`: the working rules, and `docs/AI-HANDBOOK.md`: the long version
- `docs/codemap/`: one line for every class, the quickest way to find one
- `docs/vault/Home.md`: current versions, plans and decisions
- `tools/`: scripts that make art, data and structures; `changes/README.md`: the note each pull request adds

## Credits

### Samurai, eastern and knightly gear by theblackchimera

The samurai armour, kabuto, masks, ronin clothes and sashimono in Kingdoms were created by
theblackchimera and come from
[Chimera's Knights](https://www.curseforge.com/minecraft-bedrock/addons/chimeras-knights).
So were the eastern armour, weapons and bows from his Bedrock Epic Knights, and its helms,
cloaks, surcoats and arms that the Java Epic Knights doesn't have. theblackchimera gave permission for this free Java port. Find his work on
[MCPEDL](https://mcpedl.com/the-epic-knights-mod/) and join his
[Discord](https://discord.gg/zuaKtm3ngt).

See the [asset terms](licenses/chimeras-knights.md).
