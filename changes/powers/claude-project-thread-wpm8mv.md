# Body menu opens on things too (corpses from Jaymo's Kitchen)
- `BodyMenu` takes options for non-living bodies through two object shares: `jaymos:body_menu_thing_kinds` (which
  entities count) and `jaymos:body_menu_things` (rows: id, order, offered, step). A tap on one opens the same menu
  beside the crosshair; a hold passes through so the mod's own drag still starts. `BodyMenuScreen` stays open for them.
- Kitchen uses it for corpses (pull arrow, search, take bone, drag, lift, throw, let go).
- Built (compileJava + client); not played.
