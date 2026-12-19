# The wild lost castle: a garrisoned castle far out, a cartographer's map, a fief or a crown once cleared
Andy's castle pick c4 (2026-12-19).
- **Where**: the world now makes a wild Lost Castle (the pattern book's, jack-bagel's, 116 across) now and then: at most
  one in 64 chunks each way, only in plains, taiga and snowy land, never on water, never within 1,500 blocks of the
  world's middle, and never within 8 chunks of anything lived in (it is an illager hold). It stands as its builders left
  it: its End portal frames in their ring, silverfish in some of its stone, its chests and barrels stocked (woodland
  mansion loot).
- **The map**: cartographers may offer a Lost Castle Map at their third level (14 emeralds and a compass), marking the
  nearest one with a red X.
- **The garrison**: when a player first comes within about 112 blocks, its garrison is there: 8 vindicators and 5
  pillagers through its main floor and an evoker, their captain, in its great hall, all kept to the castle. On Peaceful,
  where no illager may stand, bandits hold it instead (a barbarian camp in the castle).
- **Cleared**: when none of the garrison is left within 48 blocks of its walls (or the bandits' camp has fallen), the
  castle is cleared. The nearest kingdom within 600 blocks with room for another fief then moves in once nobody is within
  64 blocks, and it becomes that kingdom's fiefdom. Until then a player can claim it with a crown while standing in it:
  the new kingdom's throne goes in its hall.
- Taken by a realm or a crown, it becomes a lived-in seat: its portal frames turn to carved stone with a chest in the
  ring (a vault), its silverfish stone turns plain, and its unopened chests are emptied.
- `LostCastles` (structure type and structure `jaymoskingdoms:lost_castle`, set `lost_castles`), `SeatCompounds.BookCastle`
  gains a lived/wild flag, `KingdomEvents.found` takes a cleared lost castle for a crown, trade
  `jaymoskingdoms:cartographer/3/emerald_and_compass_lost_castle_map`, tags `on_lost_castle_maps`, `holds_apart`,
  `illager_holds`.
- Built; not played.
