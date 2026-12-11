# Held players no longer float forever after logging out
- **Fix**: a player held up with gravity off by Time Stop, the web whip, Skyfall or the lash's heave, who logged out
  while held, was saved with no gravity, and since the move only turned gravity back on for players still online, they
  floated for good when they came back. A held player now gets gravity back as they log out, and anyone joining with a
  hold left over (a server stop or crash mid-hold) gets it back as they join. Creatures saved mid-hold get it back when
  they load. Gravity that was already off before the hold (another power's, a command's) is left alone.
- **Fix**: a creature the lash was heaving overhead stayed weightless if the wielder logged out mid-heave, or if it
  got out of the lash's hold before the slam. It now falls.
- Classes: `core/HeldAloft` (new: marks a hold with an entity tag, clears it on logout, join and load),
  `ChronoTimeStop`, `WebWhip`, `GravitySkyfall`, `armory/Lash`.
- Built by CI; not played.
