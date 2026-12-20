# company groups on the Companions page, no commands
- **Groups**: the H menu's Companions page has a Groups button under the list (once you have soldiers or groups). It turns
  the page to your company's groups: up to 8, each with how many are in it and its standing order. The last row makes a new
  group (type a name, Make group or Enter). The picked group has four standing orders it keeps while you're away: Follow
  you, Hold here (where each stands now), Patrol (its route, marked with the surveyor's rod; Mark route sends the rod and
  your orders to that group) and Guard a post (keep the spot, fight what comes, walk back). Soldiers away when an order is
  given take it when they're next loaded. Also Add everyone near, a name box with Rename, Clear route and Break up.
- **A soldier's card**: shows their group, a button that moves them to the next group (or out of any after the last), and
  Let go, pressed twice, which dismisses them exactly as `/company dismiss` did.
- The group key and the orders screen's Next group step through the new groups too (an empty one as well, so you can mark
  its route before anyone is in it).
- `/company group`, `/company ungroup` and `/company dismiss` are operator-only now.
- Groups, their orders and who is in which are kept in the company's saved roll (`Company.Roll`); the server checks every
  act (your soldier, loaded within 96 blocks for one, 24 blocks for everyone near, 8 groups, names up to 16 letters).
- Classes: `CompanyGroups` (new), `Company` (Group, the roll's groups, `hear`, `keepGroup`), `CompanionRoster`, client
  `CompanionsScreen`; lang part `company-groups.json`.
- Built; not played.
