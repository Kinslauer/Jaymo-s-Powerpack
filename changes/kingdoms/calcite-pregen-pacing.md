# Chunky gives way to players and keeps memory flat
- **Players first**: while any player is waiting on new land (a chunk within 2 of theirs not loaded yet), every
  running Chunky task is paused so the workers make that player's land first. Five seconds after nobody is waiting,
  the tasks Kingdoms paused carry on; a task someone paused by hand is left alone. The console logs each pause and
  carry-on. Andy's Calcite pick, 2026-12-11 (Calcite's own pregen does this).
- **Flat memory**: while a Chunky task runs, the world is saved with a flush every 2 minutes, as `save-all flush`
  does. Calcite's benchmark found Fabric with Chunky let loaded chunks pile up (14 GB in under 7 minutes on their
  machine) and a flush every 2 minutes held it at 3 to 4.5 GB for an 8% slower run; the Deck's server has a 5 GB heap.
- `PregenPacing` (Chunky's own API, `compileOnly`, never required; nothing happens without Chunky).
- Built; not run on a server, not checked with C2ME.
