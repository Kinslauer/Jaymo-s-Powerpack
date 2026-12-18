# A-Life: the world goes on without you

Andy's ask (2026-12-18): "research how the stalker series handles ... npc activities? its called a life in that they operate
the world with or without you". Research doc (Claude Doc): https://claude.ai/artifact/FCAwM3Jxi6VrVWPeeeTTNz. Picks page:
https://claude.ai/artifact/NafZKDfk5jG4qqH1AqBM6F (db picks/andy). Andy took every suggestion (option 0); his only note,
on b1: "expand on what each can do now that all systems are connected". Main pack only (Kingdoms, with Kitchen bodies).

## The six parts (o1), one PR each, in this order
1. **The board** (b1-b7): `Board` (one way of travelling unseen: move, walk in out of sight at 96, back on paper at
   128, budget 24 a tick, near 20 t / far 100 t, daily `[board]` line), `BoardPlaces` (places from the records we keep),
   `Bands` + `BandKits` (patrols, adventurers, bandits, hunters, pilgrims, merchants, monster packs; stays, night
   places, scoring by kind, temper/creed, hour, rain, war, distance). Caravans, Couriers, Envoys, Elders, Emigrants,
   HuntingParties and CampRaiders are `Board.Traveller`s now. b1 cross-system: lone walkers keep company
   (`Board.onward`), caravans rest the night at inns/wells/crossroads, patrols favour caravan roads, hunting parties
   go to board hunting grounds, hunters' bands sell game home (`Caravans.deliver`).
2. **Meetings and aftermath** (m1-m4, a1-a2): two records within ~24 blocks on paper fight in rounds (power from each
   member's fight skill, Valor rank, gear; losers fall one at a time, downed; winners' skill grows); bandits ambush
   caravans/travellers/pilgrims, patrols hunt bandits and monster packs, realms at war hit each other's patrols,
   monster packs hunt in their hours; bandits rob and leave or take captive, monsters kill, patrols arrest bandits to the
   cells; friendly bands share a fire, trade, pass news. Aftermath left in the world: Kitchen corpses in their own gear
   (stripped if bandits won), downed survivors if recent, broken cart and spilled goods, crows; rots on the Kitchen
   clock; looters and bearers as for any body. Companions travelling together (b1) fight together.
   Built: `Meetings` (`Board.Fights` on every traveller: fighters / fall / won / fled / robbed; events `board_events`,
   captives and crooks `board_pending`), `Aftermaths` (`board_aftermaths`), `BandKits.make(level, home, goal, kind, at)`.
3. **Word** (w1-w3): survivors, witnesses, passers-by and innkeepers tell it (hail "Any news?", bubbles between
   townsfolk, town board); ambushes and who won, a band never back, monsters seen, a camp cleared, a named person dead,
   caravan prices; word and CrimeWord survive a restart.
   Built: `RoadWord` (`road_word`, distance delay SETS_OUT 1200 + 10 t/block within 900, innkeepers half, SAW on survivors,
   hail ASK_NEWS, townsfolk chats, TownNotices `town|word.<id>|...`), `CrimeWord.KEPT` (`crime_word`).
4. **Named parties** (n1-n3): 6-12 named adventurers / sellswords / Valor folk parties a world (more by world tier),
   replaced after a wipe; meet them in towns, find them dead, hear of them; talk, trade, travel with, hire like drifters;
   rivals may turn on you.
   Built: `NamedParties` (`named_parties`; band kind `NAMED`, members `named:<party>:<n>` made by name with MCA's
   wayfarer maker; goals glory/coin/war/road weight `Bands.choose`; `Meetings` victory/killed; hails PARTY_WHO,
   PARTY_TRADE, PARTY_WALK, PARTY_PART; hire through `Drifters.use`, `Bands.leave` on hire).
5. **Lairs and camps** (l1-l3): wolves/big cats keep territory and hunt dusk/night, undead by night, beasts shelter in
   storms; cleared lair empty 3-7 days then refills only with no player within ~150; destroyed camp stays gone but a new
   band may claim the ground; camps regrow lost people slowly, unseen.
   Built: `BoardLairs` (`board_lairs` dens: cap, empty-until, last grow; `camp_owed`/`camp_owed_at`; big cats member
   kind `cat`; territory 250 and storm shelter in `Bands.choose`; den empty 3-7 days via `Bands.drop`; `Camps.refound`
   for a claim, word `camp_claimed`).
6. **Towns and the land** (c1-c5): town rolled forward on load; storms/blood moons/quakes send bands to shelter, caught
   outside take losses (word); off-screen realm patrol fights add war tension, fighting bandits together warms realms;
   contested spots (wells, crossroads shrines, road fires) shared or fought over; pay a caravan master or band leader to
   ride along, skip ahead by sleeping in the cart, ambushes still possible.
   Built: `TownCatchUp` (`town_seen`; people by hour, fields, hand gatherers' stores, burials), `BoardLand` (hazard
   shelter + losses with word `caught_*`, rival patrol clashes 25% and tension, bandits fought together ease it, wells,
   crossroads and shrines shared or `spot_quarrel`), `RideAlong` (hails RIDE_ALONG/RIDE_SLEEP/RIDE_LEAVE, fare, waits for
   the rider, sleep = set down 24 short with an ambush chance).

Lore: one entry per part, waiting for Andy's OK each time (part 1 "The roads are never empty" approved 2026-12-18; part 2 draft:
/mnt/project-files/alife-picks/lore-draft-2.md).
