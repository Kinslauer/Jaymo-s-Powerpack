# Field Guide plan

Field Guide (CurseForge field-guide, evanbones + Kobber, github.com/evanbones/Field-Guide): code MIT, art All Rights
Reserved. Shipped unchanged from its Fabric 26.3 build (1.27.2+26.3, Modrinth 6TD05fyJ). Every tie lives in our own
code behind `com.jaymoskingdoms.fieldguide.FieldGuide`, which does nothing when the mod is missing.

Pick list: https://claude.ai/artifact/EXvmMdhZqSBEygTLBnJ8YW (24 of 26 picked; fg-categories was added back when Andy
said "add our own chapters"; fg-notes left out: pages stay blank apart from hints).

## Andy's answers
- Scans teach shapes once a Druid can wild shape.
- Pages stay blank apart from Ranger lessons, the grove druid and the Bestiary.
- Our own chapters replace Animals and Monsters.

## Defaults waiting on cards (constants in `FieldGuideTies`)
| Card | Default | Constant |
|---|---|---|
| Share of a chapter that counts | three quarters | `CHAPTER_SHARE` 0.75 |
| Circle gifts | one per circle (Moon damage, Spores haze reach, Land kept scroll) | `MOON_GIFT` 0.10, `SPORE_REACH` 1.5 |
| Herb pages | use hint + remedies a quarter stronger | `PLANT_STRENGTH` 1.25 |
| Forest watchers | warm greeting + half-price leaf cloak | `WATCHER_PRICE` 0.5 |
| Ranger naked eye | 16 blocks | `RANGER_EYE` 16 |

## Patches (one PR)
1. **Bring it in**: packMods entry, `FieldGuidePreset` settings, H menu plate, B key unbound, Animal Dictionary recipe
   off, chapter files (`data/jaymoskingdoms/fieldguide/categories`, `zz_*` overrides), `Chapters` sorting.
2. **Ranger**: quarry stars from new pages, second land from a chapter, naked-eye scans, spoor and trail pages,
   forest watcher greeting/price, ranger lessons.
3. **Druid**: scans count as study (`BeastForms.studied`), circle gifts, grove druid "ask about the wild" answer.
4. **Everyone**: Bestiary lines and plant use lines on pages, Jade "Unknown beast", page badges, Kitchen seasons,
   Scouter study writes the page, herb page remedy bonus.

## Where the build differs from the pick text
- Dung pages come from reading spoor (sneak + right click), not from scanning the pile, because one pile can name
  many beasts.
- "Unknown beast" swaps Field Guide's Jade key with a mixin, since lang override order between mods is not reliable.
- Page words are put together on the client from synced data (hints, Bestiary notes), because the server cannot
  read our lang files.
- Land circle gift keeps one used scroll a day (the scroll stays in hand at the final use).

## Not checked
Nothing has been played. Mixin targets were checked against the jar's bytecode; categories, the H menu plate and
the Jade name need a game run.
