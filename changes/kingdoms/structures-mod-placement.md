# Structures mod: every structure placed for a reason
- **New structures in the pack**: GaraKrral's Structures (4.6) and Structures+ (3.2) ship unchanged (their licence allows
  modpacks but no edits), and Kingdoms gives each Structures building a reason to stand where it does, through its own tags:
  - **Lone homes**: the farmstead cottage, mangrove stilt hut and overgrown manor stand within a day's ride of a town (homesteads),
    and farms can spawn beside them. The two-storey trading house stands on the road in, within about 300 blocks of a town.
  - **Camps and work sites**: the red pavilion camp pitches 100 to 400 blocks out from a town; log piles and tree swings stand
    within about 100 blocks of a home, and only a share of them (half the log piles, a third of the swings).
  - **Watch and war**: the stone turret joins the fire watches on realm borders. The illager fort keeps at least 130 blocks from
    anything lived in. The castle under siege only stands where an illager hold (our illager sites, pillager outposts, the
    illager fort) lies within about 250 blocks to have sent the army.
  - **Ruins**: the stone corner and mossy hall are ruins with heirs (a living town near, or harsh land); the ruined council
    chamber joins our old cities (never on anything lived in); the silverfish keep stands at least 190 blocks from anything
    lived in.
  - **Shrines**: the mossy chick statues are harvest shrines, only within about 100 blocks of a farm's fields, and only one in four.
  - The Nether pit and End ship keep their own placement for now.
- **Inside the buildings** (`StructuresModSites`, added to each Structures piece as it places, their files untouched):
  - The tree swings come without their wild wolves (they'd be at the family's sheep), and the acacia swing's starter
    bonus chest is an ordinary house chest.
  - The silverfish keep is a Stormborn tomb now: its zombie spawners raise draugr, its skeleton spawners silver skeletons,
    and a sleeping Skeleton Lord stands in the middle of its top floor.
  - The illager fort's pillager and vindicator spawners are gone; two illagers stand where each one was and stay, so the
    fort is held, not a mob farm. The villagers locked in it are real captives now, held for the nearest town, so
    freeing them works like any other captive.
  - The castle under siege waits, frozen, until a player first comes within about 80 blocks; then the battle starts in
    front of them, and whoever wins holds the castle.
- `PlacementReasons`: four new rules (`shrines_by_fields`, `lairs_apart`, `holds_apart`, `sieges_by_holds`) and thinning
  (`thin_quarter` / `thin_third` / `thin_half`, a seed-and-chunk roll that leaves the structure's own layout alone).
- Fix: the five old-age ruins (anvil, court, deep, pillared, truth) wrote their stone golem's spawn as `minCount`/`maxCount`,
  which 26.3 rejects ("No key count"), so the game refused Kingdoms' worldgen data. Now `count`.
- Tested: a Kingdoms dev server boots with both jars, no data errors, and the start-up log lists no Structures building without
  a reason; `locate` finds the cottage and trading house (before the inside changes, which are built but not run). Not played. Structures+'s nine buildings get their own pick list next.
