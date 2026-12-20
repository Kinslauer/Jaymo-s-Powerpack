# town plan: a realm map you plan from, on the building plan and the mason's table
- **Opening it**: use a blank building plan on the land of a realm (or village) you belong to, or press **Town plan** on
  a mason's table that stands on that land. Only its members can open it; shutting it from a table goes back to the
  table. The plan's tooltip says so.
- **What it shows**: a top-down map of the realm's land and two chunks round it, the ground coloured as a vanilla map
  colours it (read by the server from loaded chunks, a sample every 2 blocks, kept per realm and sent once, only changed
  chunks again; ground nobody has been near shows dark). On it: the realm's border in its colour, the land outside it
  shaded, the seat, the storehouse, every finished building (ruins and wall pieces in their own colours), what's going
  up, the marked plots (green waiting, gold being built, grey built, with their numbers when zoomed in), the King's Roads
  and the town wall. Scroll to zoom, drag to move, hover for what's there (a building's name, a plot's state, how far a
  building is along, whose land it is).
- **What a lord (or the sovereign) does on it**: drag out a plot (5 to 32 a side, on the realm's land, never over its
  seat, its buildings or what's going up; the floor is the ground's height there); click a plot, then **Choose
  building** for the buildings in the growth order that fit it, or **Let the builders decide**; **Clear plot** (two
  presses). **Claim land**: the chunks beside the realm's land it may claim show gold; a click claims one for the same
  price and rules the realm's own growth claims by (4 from its treasury, unheld, within the furthest its land may reach,
  not in a war or an attack). The right side shows what the builders are putting up, how far along, whether they're
  waiting for materials, and what they still need. Answers show at the bottom of the plan, not in chat.
- `/kingdom plot ...` and `/kingdom project` are operator-only now. Stakes and the surveyor's rod still mark plots.
  The sovereign may now mark plots too (stakes, rod and plan), as lords could.
- Classes: `TownPlan`, `TownPlanNet`, client `TownPlanScreen`; `Plots` (by-id clear and choose, answers through
  `MasonTable.tell`), `MasonTable`/`MasonNet`/`MasonScreen` (the button and the blank plan), `HavenGrowth.furthest`,
  `BuildCommands`. Lines and markers carry a kind, so a street layer (`TownPlan.addLayer`) and scouts' sightings
  (`TownPlan.addMarkers`) can be added later without a new payload.
- Built; not played.
