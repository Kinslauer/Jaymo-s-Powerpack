# The dead get the same body controls as the downed: lift from a drag, tap for the body menu
- Andy (2026-12-01): "make it consistent and also the interact window with all the options".
- **Sneak + right-click while dragging a corpse now lifts it into your arms**, like a dragged downed person
  (`CorpseEntity.liftFromDrag`). Too heavy or too big to lift says so and you keep dragging. Throwing moved to the menu.
- **A tap of use on a lying corpse opens Jaymo's Powers' body menu** by the crosshair (`CorpseMenu`, through the
  `jaymos:body_menu_things` / `jaymos:body_menu_thing_kinds` shares) with what fits: Pull the arrow, Search / Take the
  bone, Drag, Lift. Tapping the body you're dragging gives Lift, Throw (the old sneak heave) and Let go. Holding use
  still starts the drag at once; a click on a block while dragging still swings it to that spot.
- Pocket-sized bodies keep the old tap. Without Jaymo's Powers the tap works as before (`CorpseEntity.tapMenu`).
- Carried bodies can't be pointed at, so they keep the click controls (block = set down there, air = drop, sneak = throw).
- Built (Kitchen compileJava + client); not played.
