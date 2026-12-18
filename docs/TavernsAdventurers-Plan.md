# Taverns and Adventurers plan

Andy (2026-12-18) linked Taverns & Adventurers (CurseForge 1740114, YourLocalHyper, mod id `adventurersguild`):
"the exact taverns we need ... they have adventurers and cooks and hustle and bustle and more importantly, ROOM".
He picked all 21 rows of the pick page (https://claude.ai/artifact/Ujz3ogerHK3JEHoDVEPqRa, db `picks/andy`, saved
2026-12-18 19:10 UTC) on the suggested answer, with no notes. Research files: `/mnt/project-files/taverns-adventurers/`.

## What we can use

- The mod is MIT (LICENSE inside the jar). It only exists for 1.21.1 and 1.20.1, so it can't ship in our 26.3 pack.
  MIT lets us port its code, buildings and art with the notice.
- Its eight tavern templates (`data/adventurersguild/structure/tavern/tier1-8.nbt`, all spruce) are the "room":
  21x25, 21x25, 23x25, 23x25, 23x39, then 50x39 for tiers 6-8. Ours today are 11 to 22 across.
- Its sound recordings (fire, chatter, six mug clinks) don't say where they came from, so we record or find CC0 ones.
- It has no cooks or barkeeps; its "kitchen" is a room bonus. Our chefs, meals, bards, carousing, rumours, lodging,
  wayside inns and adventuring companies already go further, so those stay ours.

## Patches (Kingdoms; one PR at a time, merged when green)

### PR 1. Room (r1, r2, r3)
- `tools/library_import.py` gains a `taverns_adventurers` source: the pinned jar (CF file 10022618), the eight
  templates shipped as library books `ta_tavern_tier1..8` with the MIT notice in `LIBRARY-CREDITS.md` and
  `library-licences/`. The guild's own blocks are swapped: spoils barrels become barrels, the 2x2 expedition board
  goes (our bounty board stands in its place at build time), blank signs go. An entrance jigsaw is added in front of
  the door so the converter turns the front the right way.
- `GuildTaverns` (new) chooses the tier for a settlement: villages and fiefs tier 2-3, towns (kingdoms) tier 4-5, a
  capital or a trade city tier 6-8. Wealth moves it within the band. Spruce turns into the realm's wood, cobble and
  stone into the realm's stone, so a desert tavern is sandstone and jungle wood.
- Any settlement of 24+ people builds a tavern (no longer only rich kingdoms with nothing left to build).
- A roadside adventurers' lodge (tier 4-5) stands alone by the road, rarer than the D&T taverns, and holds a bigger
  company. D&T taverns keep the small companies.

### PR 2. Bustle (r4, h1-h5)
Built in two halves: 2a = h1 sound, h2 company size, h3 arrivals/welcome/supper bell (plus a chef for lodges);
2b = h5 barkeep and pot-boy, r4 rooms, h4 wishes.
Treasury: their templates have no gold hoard, so it starts when someone sets gold blocks by a chest or barrel; the
hoard grows from the tavern's takings (hire fees, rumours) now, and from trips' loot in PR 4.
- Rooms as places: chef in the kitchen, healer in the infirmary (hurt heal twice as fast in its beds), rumour-teller
  in the map room (cheaper rumours), companions re-arm at the armoury, a hoard that grows block by block.
- Our own tavern ambience from CC0 recordings; the crowd sound swells with the head count, mugs clink at taken tables.
- Company size follows the building: about one per two seats, up to 12, with evening townsfolk on top.
- Arrivals by size, a welcome at the door (bubbles), a supper bell that gathers people.
- Each adventurer's wish for the tavern from their personality; met wishes keep them longer and fighting better.
- A barkeep who pours, and a pot-boy or serving girl who carries the chef's dishes to tables.

### PR 3. Your own tavern and members (g1-g3, g7, g8)
- 3a (g1, g2): buy the town's guild tavern from its steward (250 a tier), or order tier 1 or 2 from the town's
  builders; then ask them to grow it to the next tier round itself (`HouseOrders` GROW orders: the tiers were drawn
  one round the last, `GuildTaverns.within` finds where the smaller one sits in the bigger), paid in full like a
  mending, with your materials or the stores'. The tavern stays in the town's book, so its company and suppers run.
- 3b (g3, g7), `TavernMembers`: an adventurer of the company in your own guild tavern signs on (their price, free once
  known); members keep their seat, eat and drink with the company, sleep in the tavern's beds at night, never take to
  the road; places by tier 3/5/8/12/16/20/24/28. Hand a member a weapon, shield or armour piece and they wear it,
  setting their own aside; ask for it back or let them go and it comes back. The armoury kits members out too. Members
  level from fights won (capped near your level) and take one way at each crossroads of their class's tree their level
  reaches, shown on their card; each way taken: +10% to their class's fight move, +2 health.
- g8 (tempers from MCA personality and leanings, bonds from `Bonds`) changes trips, so it is built with PR 4.

### PR 4. Trips, raids and the fallen (g4-g6, g8), `TavernTrips`
- Ask a member to take a party out (up to 4 fit members, 1000-9000 by day): to the place the talk is of
  (`Rumours.place`) or one of the two nearest barbarian/orc/goblin camps within 640 blocks. Each needs a bite of food
  from the house's barrels or chests. They walk out; unseen (48 blocks), they leave the world (as `CampOutings`).
- Reckoned on return against the place (talk: 20 + 1 per 40 blocks; camp: 40 + 8 per growth) and the party (level,
  branches, health, tempers, close pairs). Spoils from vanilla buried-treasure / pillager-outpost tables into the
  house's barrels with a written report; a share on the takings; two wins each to survivors; survivors' bonds grow.
- Death 4% won / 20% lost each (bold x1.3, a careful one in the party x0.6, loyal x0.75); the body is laid by the
  door for the town's gravediggers; names kept per tavern and written on a sign headed "Fallen"/"Memorial".
- "Come with me" (up to 6 follow, still members), "Go back to the tavern". Real places only; nothing spawned.
- Tempers from MCA personality + `Comrades` leanings: bold, careful, greedy, steady. Bonds via `Bonds` keyed by the
  other member's id.

### PR 5. Board, renown (5a, g9) and guild furniture (5b, g10; g11 left out)
- 5a `TavernGuild`: the bounty board in a guild tavern (their expedition board, swapped for ours on import) gets copies
  of what's pinned on its town's own board, carried in by town folk as patrons (one at a time, by day, every 2-4
  minutes); copies come down when the town's board drops them. Renown per tavern: trip 2, raid 3, bounty paid to its
  master 3, quest paid 1; Unknown 0, Known 10, Respected 30, Famed 70, Legendary 150. Each step: +1 level for
  adventurers coming in, +25% trip pay; a member says it aloud; members' cards show it.
- 5b-1 `GuildFurniture`: three crafted pieces with our own art. Guild bell (iron, bell, stripped dark oak log): calls the
  house's company to their seats. Ledger stand (spruce planks, book and quill, spruce log): a fresh written ledger each
  use, the old copy torn up: name and renown, places, the roll (class, level, ways taken, "out on the road"), the
  chronicle of the last 24 trips (day, kind, where, won or lost, who fell) and the memorial. War table (ink, map, dark
  oak planks, sticks): a map round the house, red cross for the rumour place, red marks for camps, white points for
  parties out. Bell rings for any tavern; ledger and map only in your own guild tavern.
- 5b-2 `GuildStores`: supply crate (3 rows; a party's food comes from crates first), spoils barrels banded in iron (3
  rows, barrel + 2 iron), gold (4 rows, + 2 gold) and diamond (6 rows, + 2 diamonds); trips stow spoils in the biggest
  band first, then plain barrels. Gold hoard: piles 1-4, each a gold block's worth; counts as treasury gold, takings
  raise a hoard before starting a new pile, new piles are hoards; broken = 9 gold ingots a step. No charter.

## Lore
Each PR adds a Lore.md paragraph and waits for Andy's OK on it.
