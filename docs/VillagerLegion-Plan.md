# Villager Legion: what Kingdoms borrows

Andy's ask (2026-12-20): the Forge mod "Villager Legion: The Ticket" (Forge 1.20.1, outdated) "has the city building and
formations i want. does it have anything or logic we dont yet use that could help?" Villager Legion is **All Rights
Reserved** and publishes no source: we take ideas only. Our own code, names and art; nothing of its code, names or art.

Most of it Kingdoms already had (formations, companies and ranks, war parties, plots, builders, roads, storehouses, the
town bell). Andy picked these twelve gaps from the picks page (db `picks/andy`); each is one Kingdoms PR built on the
system it names.

## The picks
- **p1 Realm map you plan from**: the realm's map on the blank building plan / at the mason's table, to plan where things go.
- **p2 Street plans**: lay out streets, and NPC towns plan proper streets too, with elevation and pathfinding.
- **p3 Your realm's walls**: a player realm's walls, towers and gates go up as it grows (today only villages wall up).
- **p4 Growth ladder**: camp, village, town, city, shown on the Faction tab with what the next step needs.
- **r1 Recruiting hall**: a building where soldiers are taken on.
- **r2 Call to arms**: the realm's people take up arms when called.
- **c1 Groups without commands**: make and order groups from the Companions page, no `/company group`.
- **c2 Marshal's staff**: point-and-click orders with a held staff.
- **c3 Recall horn**: one blow calls everyone of yours back.
- **c4 Scouts who report back**: scouts ride out and bring word of what they saw.
- **c5 Ranks you can see**: rank crests on soldiers.
- **w1 War, peace and leaving from the desk**: no `/kingdom` command needed to run your part in a realm.

Not picked: r3 a cap on company size, w2 hard land protection.

## Part 1: w1, war, peace and leaving from the desk
- The ruler's desk (`RulersDesk`, `DiplomacyNet`, `RulersDeskScreen`) opens for the sovereign as before and now also for a
  lord of the realm at an audience with its ruler. For the realm picked: the war between your sides (declared or under
  way, minutes, score, peace offers, what peace now would bring), Declare war (two clicks), Offer peace and Accept peace;
  on the left, the realm's creed and, while its lords may choose it, Adopt. Treaties stay the sovereign's.
- The Faction tab (`FactionScreen`, `MenuNet`): Pay in (10, 50, 100, 500 silver from your purse), Join the war, Leave
  realm (two clicks; Forswear for a horde oath), your purse and your name with your realm, and on the right Realms /
  Name / Wars views.
- The same server methods as the commands: `Wars.declare`, `WarCommands.makePeace`, `WarCommands.adoptCreed`,
  `KingdomCommands.leave`, `KingdomCommands.deposit`, `WarParties.join`. Those commands are operators' now:
  `/kingdom war status|declare|peace|join|tensions|creed` and `/kingdom leave|deposit|reputation|info` (info: a town's
  ledger tells the same). `/kingdom pledge` and `serve` stay, because the ruler's audience and a warden's offer run them
  from a click in talk; `/kingdom list` stays (no screen lists every realm yet).
