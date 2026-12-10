# Sea tides find the sea in a stacked world
- The moving sea (`/tides on`) watched no shore at all on a One Dimension world (the friends' server): it looked for the sea at the level's own sea level, which in a stacked world is the top band's (the Cloud Sea's, -64). It now reads the Overworld band's own sea level, shifted into place (`Stacked.seaLevel`). The tidal stream along the shore (`TideStream`) had the same fault on the server and is fixed the same way; on the client it still reads the level's own.
- Built; checked by compiling. Not run in a stacked world.
