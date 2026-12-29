# RPG ports plan

Andy ticked all 15 rows on 2026-12-28 (`Picklists/RPG ports pick-list.md`), no notes. Answers: an AI wrote the folder from
nothing for us (`rp-ours`); the guilds are three houses inside the adventurers' guild (`rp-houses`).
Written against `origin/master` at 640ec75367 (Powers 0.40.6, Kingdoms 0.27.6, Kitchen 0.10.37). Nothing is built yet.

## Rules every patch keeps
- The folder's names may be kept. Its code and art are not used: they are one template with recoloured shapes.
- No commands for players, no discovery chat text, no new keys. Uses go on right click, the reply wheel or the skill bar.
- Relics are trinkets, not weapons: weapon arts belong to the Arsenal's Close stance (Andy, 2026-12-02).
- Kingdoms reaches Powers and Kitchen only through their compat classes.
- Every number here is a starting point, a constant at the top of its class. Read `docs/Craft-Guide.md` before each patch.

## Patch 1: The three houses (Kingdoms): rg-three, rg-standing
- **Houses:** the Gilded Compass (trips and trade), the Ashborne Watch (camps, bounties, monsters), the Thornward Syndicate
  (whispers and the dark half of the side jobs).
- Every guild tavern (`GuildTaverns`) flies one house's colours, chosen from its place and kept for good. A player who holds a
  tavern (`HouseOrders.guild`) picks its house from its steward and may change it, at a cost in standing.
- **Standing:** new, per player and house, saved and kept through death like `Reputation`. It rises where `TavernGuild` is already
  told of a job: `Bounties`, `Quests`, `TavernTrips`. Work for one house takes a smaller share off the other two.
- Shown by greetings, hire prices and the ledger stand (`GuildFurniture`), not a bar. Low standing means a cold welcome and dear
  hires, never an attack on sight.

## Patch 2: Your own name (Kingdoms): ga-rank, ga-mark, ga-horn, rg-seal
- **Rank:** five steps, from finished jobs, beside the tavern's renown and not instead of it. It opens harder board work and better
  hires. It adds no damage (the mod's +8% a rank is left out).
- **Mark:** one token that shows your rank, handed over by a guild tavern's folk, replaced there if lost.
- **Horn:** calls the guild members following you (`TavernMembers`, `TavernTrips`) to your side and steadies them. Its own item, so
  it never clashes with the goat horn's rally and howl.
- **Seal:** a bauble in the **charm** slot (amulet is the wreaths'). Given by a house at high standing; one house's at a time.
  Compass: better prices. Watch: your company takes less harm. Syndicate: quieter steps. It goes dull if standing falls.

## Patch 3: Relics to find (Powers items, Kingdoms loot): fr-storm, fr-lens, fr-shard, fr-tide
- **Storm compass:** its needle turns to the nearest storm. Lightning striking near fills it, one charge at a time; use spends it as
  one strike where you look.
- **Guardian's gaze lens:** ocean monuments. Hold use on a foe and the beam builds; losing sight breaks it.
- **Void-rift shard:** End cities. Steps you to a safe standing place in sight, never into a block; wears out.
- **Tide-caller's diadem:** ocean ruins. A head bauble; mends friends near you, more in rain or water. Never mends foes.
- Each works for people without a power and has a long wait. Blasts and strikes hurt whoever is in them, by the usual rules.

## Patch 4: Hearthwine (Kitchen): fr-wine
- A drink made with Kitchen's own `Brewing`, poured into a flask with several sips. Shared by a lit campfire, everyone who drinks is
  warm and mends slowly. Away from a fire it is only a warm drink.

## Patch 5: Grave knight and knuckles (Kingdoms): dk-chains, dk-coil, ip-star
- **Rime Chains** (frost, needs Rime) and **Ruin Coil** (plague, needs Pestilence): two more skills in `GraveSkills`, nodes in
  `GraveKnightTree` for both the Paladin's and the Warlock's copy.
  - Chains: 18 blocks, held up to 7 s, a Grit save breaks them, great foes only slowed.
  - Coil: 22 blocks, heals 40% of its harm, harder for each sickness on the foe. Forbidden art, so corruption and the law apply.
- **Star metal knuckles:** a sixth pair in `Knuckles`, forged at the Smithing Anvil from `Molten.STAR_METAL`.

## Patch 6: The lake oath (Kingdoms): mw-lake
- **Andy, 2026-12-28: "the monster wardens additions should go to the hunter class".** So the oath, its quest and the sword are the
  Hunter class's own (`Classes.PlayerClass.HUNTER`), not the Hunter job's (`Careers.Job.HUNTER`), nor anyone's who isn't a Hunter.
- For a Hunter of Glassmere. A short quest to a cold lake, an oath said there, and a named silver sword to finish. It counts as
  silver (`HunterBlades.silver`). One each; no strength, speed and toughness burst as in the mod.

## Order
1 then 2 (2 needs standing). 3, 4, 5 and 6 don't depend on each other or on 1. Patches 1, 2, 5 and 6 are all Kingdoms: one merge at a time.

## Lore (Andy approved 2026-12-28; both stand in Lore.md)

> **The three houses**. The adventurers' guild has one name on the road and three tempers under its roofs. The Gilded Compass
> pays for what lies over the next hill: roads, ruins, a good price at the end of it. The Ashborne Watch began with those who stood
> guard over burned villages, and takes the work that needs a blade. The Thornward Syndicate sells what other people would rather
> keep quiet. Every guild tavern flies the colours of one. They drink together and bury each other's dead, and they keep careful
> count of who took whose work.

> **The lake oath**. At Glassmere a hunter's last lesson was given at the water. They stood in it to the knee, in the cold,
> and said aloud what they would hunt and what they would not, and the silver was put in their hand only after. The lodge is a ruin
> and nobody is left to hear it. The lake is still there, and hunters who have read the manual still go.

## Row check (15 of 15)
rg-three 1 · rg-standing 1 · rg-seal 2 · ga-rank 2 · ga-mark 2 · ga-horn 2 · fr-storm 3 · fr-lens 3 · fr-shard 3 · fr-tide 3 ·
fr-wine 4 · dk-chains 5 · dk-coil 5 · ip-star 5 · mw-lake 6
