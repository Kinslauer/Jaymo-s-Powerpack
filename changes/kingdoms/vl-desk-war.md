# War, peace and leaving from the desk (Villager Legion pick w1)
- **The ruler's desk** now makes war and peace. A lord of the realm can open it too, at an audience with its ruler (the
  sovereign still opens it at their steward). For the realm picked in the list it shows the war between your sides
  (declared and how many minutes until it begins, or under way with the minutes left at most and the score), any peace
  offer standing, and what peace now would bring (on the peace buttons' hover). A lord can **Declare war** (click twice),
  **Offer peace** and **Accept peace**. On the left, the realm's creed; while it is the lords' to choose (a players' realm
  with no overlord, at peace) a creed button shows each creed in turn and **Adopt** takes it. A realm your side is at war
  with is always listed, so peace can be made even if it lies out of reach. Treaties stay the sovereign's; a vassal's lords
  still speak for it in war. Every act is checked again on the server by the same rules as before.
- **The Faction tab** gains **Pay in** (10, 50, 100 or 500 silver from your purse into the treasury), **Join the war**
  (while a war of your side is under way), **Leave realm** (click twice; **Forswear** for a horde oath), your purse and
  your name with your own realm, and on the right three views: Realms (the relations, as before), Name (what each
  settlement and realm you know thinks of you) and Wars (your realm's wars, time, score and peace offers).
- A peace offer now tells the other side's lords to answer it at their ruler's desk instead of a chat link.
- `/kingdom war status|declare|peace|join|tensions|creed` and `/kingdom leave|deposit|reputation|info` are for operators
  now. `/kingdom pledge`, `serve` and `list` stay.
- Classes: `RulersDesk`, `DiplomacyNet`, `RulersDeskScreen`, `MenuNet`, `FactionScreen`, `WarCommands` (`makePeace`,
  `adoptCreed`, `creedFree`), `KingdomCommands` (`leave`, `deposit`), `WarParties#canJoin`, `Wars#offer`,
  `KingdomEvents#audience`. Plan: `docs/VillagerLegion-Plan.md`.
- Built; not played.
