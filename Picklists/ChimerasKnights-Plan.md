# Epic Knights and Chimera's Knights: plan

Andy (2026-12-25) linked theblackchimera's Bedrock add-on **The Epic Knights Mod** and asked him on the CurseForge
forum whether his work could come to Java. Pick page: https://claude.ai/artifact/7ZvLbAfMbjo41XfJeAgP8Y (db doc
`picks/andy`, saved 2026-12-25 12:21Z). Cloud thread: "Port Epic Knights add-on to Java"
(cmsg_017LSt6rWz6CzxSGvzDd41XWNTyitco4FayWHHcXrvi9tc). Andy: "put all of it on the vault, and I'll have bots pick it up".

## Permission and its terms (read before touching any of his files)

- 12-25, theblackchimera: "You absolutely have the green light to drag my assets over to Java 26.3 ... We've got a deal
  as long as you don't try to sell them off directly without my blessing."
- 12-25, on credits, after Andy asked: "put my name right up front in the pack credits or just on a dedicated 'Created
  by theblackchimera' page and you'll be golden ... if you just give me a mention in the README and keep the links to my
  pages handy, I'll consider it fair play." So: **no title-screen line**. His name goes first among the people in the
  pack credits (`assets/jaymospowers/texts/credits.json`, read by `MapMakersCreditsMixin`, reached from the title
  screen's "Credits & attribution"), with links to his CurseForge, MCPEDL and Discord pages (take the addresses from his
  CurseForge pages), and a mention in `README`/the pack page. Added with the first PR that ships his assets (ck-2).
- Andy promised him: never reupload his Bedrock files, no outside download links, no monetised links, free pack. **The
  repo is public.** Never commit the `.mcaddon` files or the raw Bedrock folders (BP/RP) to any branch, vault-live
  included. Commit only the converted Java assets the mod uses (models, textures, structures), as any port does.
- Who made what: Chimera's Knights' manifest names only theblackchimera, so everything in it is covered. The Bedrock
  Epic Knights' manifest names "theblackchimera, iPuchinin and Magistu". Its medieval half is Magistu's (we use
  Magistu's own Java mod instead, ck-1). Its eastern and steppe half (samurai and ashigaru armour, kabuto and menpo
  variants, katana, tachi, odachi, wakizashi, ninjato, naginata, yari, jian, dao, dadao, sai, bo staff, Mongol, Saracen,
  Mamluk, Chinese mountain-pattern armour, ninja armour, travellers' robes) is NOT in Magistu's Java mod, and we don't
  know whether it is theblackchimera's or iPuchinin's. **Confirmed 2026-12-25:** "They are all definitely mine ... iPuch
  entrusted all those rights to me." They come in as ck-2b. Andy 12-25: "his permission covers everything", so
  ck-2b also takes every Bedrock-only medieval design that Magistu's Java mod lacks (royal helms, cloaks, arming sword...). The pieces
  that ship inside Chimera's Knights (its RP has its own samurai armour, jinbaori, kabuto, masks) are covered.

## Where the files are

- Andy's PC: he downloaded `EK-Beta.mcaddon` and `Chims_Knights_updated.mcaddon` on 2026-12-25 (Windows default:
  `C:\Users\toopo\Downloads`). If they aren't there, `--note` a question and set `status=blocked`.
- Cloud threads: `/mnt/project-files/epic-knights-port/source/` (private project folder; both files and the two
  permission screenshots).
- An `.mcaddon` is a zip. Chimera's Knights: `BP/` (entities: allies, enemies, minibosses, neutral, Banners; items;
  blocks; biomes; features, feature_rules; `structures/*.mcstructure`; `worldgen/` structure sets, pools, processors)
  and `RP copy/` (models/entity `*.geo.json`, textures, animations, attachables, sounds, particles, ui/bossbars).

## Andy's picks (all on the page; 22 of 24 on my suggestion)

- **cr1** credit: credits screen (settled by his 12-25 reply above, "we have the approval").
- **cr2** inside the pack: Kingdoms, in the Blossom lands (Mohknee). Free, never sold.
- **cr3 OUR OWN NAMES** for the clans and bosses; his models and textures only. His names (Yakedo, Yugure, Daimyo
  Warlord, The Oni, Kageyoshi the Enlightened, the five biome names) are not used in game. Rank words (daimyo, kensei,
  ashigaru, samurai, ronin) are ordinary words and stay. New names go in Lore.md for Andy's OK.
- **e1** Magistu's Epic Knights 10.19 linked as it is. **e2** its grid recipes for metal weapons/armour off, hammered at
  the Smithing Anvil; its steel/tin/silver/bronze count as ours. **e3** vanilla fighting until the new combat core has
  weapon kinds. **e4** side by side with our armour; Andy's note: "we will go back through all the armor, and put them
  where any are missing. I dont think Solmeri have a loadout yet. They obviously dont NEED weapons, but they do opt for
  polearms and javelins to extend their reach, and they can throw weapons like bullets, so javelins and rocks become a
  primary combat option for their race." (task `armour-loadouts-solmeri`). **e5** eastern Bedrock EK items only if his.
- **k1** two clans as two Blossom realms on Mohknee (red friendly, black hostile), each village sworn to one. **k2**
  ranks: daimyo, kensei, samurai swords and spears (sworn men), ashigaru and archers (the levy). **k3** all armour
  wearable, Kingdoms Armory beside the Ronin; Daimyo set = the plan's lord's armour, Ashen set = the shadow suit; our
  straw hat stays, his sugegasa skipped. **k4** ronin wander roads (duel or hire), bandits ambush, monks guard shrines
  and pagodas with glaives. **k5** clan patrols (foot and mounted), meetings turn into fights, ambushes; walking and
  meeting now, fighting after the core's NPC step. **k6** warlord in his own outlaw castle (one or two on Mohknee).
  **k7** the Oni as a Blossom night thing at ruined pagodas/cemeteries on dark moons. **k8** his attack animations
  converted into the new core's clips.
- **s1** large fortress = each clan's seat and the warlord's castle. **s2** keep our Blossom villages, add his markets,
  wells and animal pens. **s3** clan cemeteries, ruined cemeteries, lone pagodas; our graves and ruins stay.
- **w1** all five biomes as parts of Mohknee. **w2** fir wood set, dark bamboo, pampas grass (ours keep lilies and
  lanterns). **w3** great bear and cubs; his war horse as the clans' mount; skip his deer and black bear.
- **o1** order below. **o2** merge when the build passes, Andy tests.

## Rules for every task

- **Combat rebuild** (thread cmsg_017LSt6rWz6CzxSGvzDd41XWHkdBSvujxaAA72HjgYVoxk, memory combat-rebuild): the old
  combat is ripped out. Build nothing on Better Combat, Fighting, Guard, Blows or StringEngine. NPCs fight vanilla until
  the core's NPC step (step 8); anything that needs real fighting waits for it (ck-7).
- Models: Bedrock `.geo.json` is Blockbench's Bedrock format: open in Blockbench (headless MCP, `tools/blockbench-mcp`)
  or convert through `tools/bbmodel_geckolib.py` for GeckoLib. Armour drawn on bodies must fit MCA looks (memory
  body-fit-mca-arms: wide arms, captured pose).
- Structures: `.mcstructure` is little-endian NBT with Bedrock block names; our building library can't read it. Write a
  converter in `tools/` (Bedrock to Java block names, his custom blocks to ours) and commit only the converted `.nbt`.
- Kingdoms owns all of this (Blossom lands: `Blossom`, `BlossomVillages`, `blossomland/*`, `Armory`, `Outfits`,
  `docs/BlossomLands-Plan.md`). One Kingdoms PR merging at a time. Lore first: every new people, place or creature in
  Lore.md (Andy approves). `AGENTS.md`, `docs/Craft-Guide.md`, the Glossary and codemaps apply.

## Not on the pick page (in his files; ask Andy before building)

His war camps (`japanese_camp`: camp, training range, soldier tents, stable, smithy, walls), the Japanese castle
(`japanese_castle`: keep, walls, gatehouse; separate from the large fort), the training dummy, steel scrap and molten
steel, the floating damage numbers entity, the named monk character model (`kageyoshi_the_enlightened`). Asked in the
cloud thread 2026-12-25.
**Andy 2026-12-25 (card): "Add camps and castle"**: war camps and the Japanese castle go into ck-5; the training dummy,
steel scrap/molten steel and damage numbers are skipped. The named monk model is unasked (not built).

## Order (Inbox tasks)

1. `ck-1-epic-knights-java` (Powers/pack build): open now.
2. `ck-2-armour-masks-banners` (Kingdoms) + his credit: open now (different mod from ck-1).
2b. `ck-2b-eastern-gear` (Kingdoms): ON HOLD till ck-2 merges.
3. `ck-3-clans-ranks` (Kingdoms): ON HOLD till ck-2b merges.
4. `ck-4-land-blocks-animals` (Kingdoms): ON HOLD till ck-3 merges.
5. `ck-5-places` (Kingdoms): ON HOLD till ck-4 merges.
6. `ck-6-patrols-ronin-bandits-monks` (Kingdoms): ON HOLD till ck-5 merges.
7. `ck-7-warlord-oni` (Kingdoms): ON HOLD till ck-6 merges AND the combat rebuild's NPC step is in master.
- `armour-loadouts-solmeri` (Kingdoms): ON HOLD till ck-3 merges (both edit `Outfits`).
