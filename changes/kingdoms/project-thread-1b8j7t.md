# a lighter server - saves spread out, far land at rest
Ideas from the Antimatter mod's notes, written from scratch here (none of its code read or used). Nobody should notice any of
them but the server.
- **Autosave** (`speed/SpreadSave`): with someone on, the five-minute save hands its chunks and creatures out over 60 ticks
  instead of one. Players and world data are still saved at once; `/save-all`, a stop or any other save still saves
  everything there and then. A creature that walks into another chunk meanwhile is saved again with it.
- **Water and leaves too far away to run** (`RestingTicksMixin`): overdue ticks in land that isn't running are asked about
  every half second, not every tick.
- **Chunks already held** (`HeldChunksMixin`): asking for land that is loaded and running no longer adds a one-tick ticket.
- **"Which blocks am I in"** (`speed/InsideBlocks`): the walk over every block a creature touches is skipped where no kind of
  block in those 16-cubes does anything to whoever stands in it. Spooky Doors' doors and Powers' leaves count as doing so.
- **Two villagers after one job** (`JobRivalsMixin`): the full contest runs only when there is a rival.
- Sporelings and trufflers born with new land look for a giant mushroom only in that land, not in chunks beside it that may
  not be there yet (`GlowCreatures.nearGiant`).
- Tested by `SpeedTests` (8 game tests). Not played, and what it saves on the Deck isn't measured.
