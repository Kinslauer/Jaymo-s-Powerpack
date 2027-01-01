# menus: nothing lies over anything, the bars go away again, M is the journal
- **Glance and the bars**: with any running effect on you, the hotbar, hearts and XP bar never faded again once Caps Lock or a
  hit had brought them up (Auto HUD took each tick of an effect for a change). They go about half a second after Caps Lock
  is let go again. `Glance.quietEffects`.
- **M opens the journal**: Simple Voice Chat had its mute key on M and its off key on N, and until its first-run questions were
  answered any of its keys opened those instead, so a new player's first M showed them and not the journal. Both keys
  are unbound (Controls can set them again); both are buttons in its own menu (F6). Once, and only keys on M or N
  are cleared, a player's own choice of those two included. `KeyConflicts`.
- **H menu**: the Nanites page's title and the Sound browser's title and help line stand under the menu's bar, not behind it
  (`NanoScreen`, `SoundBrowserScreen`), and the Notices page has room for its third row of lessons ("Staying alive" lay over
  the first notice; `NoticesScreen`).
- **] wheel**: a ring's name and "Right-click: back" stand side by side on a dark strip over the ring; the second line lay on the
  ring's edge. `ActionWheelScreen`.
- **Night crew** (`crew/scenes/screens.py`, `crew/scene.py`): the front view uses its own key (F5 never lands on it, so films "from
  the front" were first person); the Wheels row is found and not taken for its neighbour; the villager, journal, wounds,
  glance, class tree and H menu scenes fail when what they show is broken.
- Type-checked; not played.
