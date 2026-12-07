# Country Roads plans roads with far fewer village lookups
- **Road planning on the Deck**: to plan a region's roads, Country Roads asks for every pair of villages 1,200 to 2,000
  blocks apart whether a shorter way round already joins them, and each time it looked up every spot each village kind
  could stand on in a box about 8,000 blocks across. That took minutes a region on the Deck, and the 2026-12-02, 12-04 and
  12-06 freeze reports all caught a planning thread in those lookups. Big searches are now answered from 512-block tiles,
  each looked through once and kept (`CountryRoadsVillageTiles`, `VillageOracleTilesMixin`): the same villages in the same
  order, so the same roads. In a standalone copy of the search, tiled answers matched the original in 3,000 random boxes,
  and 500 overlapping boxes the size of the shorter-way check took about 50 times fewer village-spot lookups.
- Small searches (boxes under 128 chunks, such as the ones made while chunks generate) run as before.
- Only with Country Roads in the pack. Built; not timed on the Deck.
