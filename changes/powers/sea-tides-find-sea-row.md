# Sea tides read the sea's height from the water
- The moving sea still watched no shore on the friends' One Dimension server after the last fix. The tides no longer trust the world's settings for where the sea's top is: the first survey near a coast looks at the water round the player (the top of the water in ocean and beach columns, every 6 blocks within 48) and takes the height most of them share (at least 6 must agree). It is then kept for the server. Until then the settings' answer is used.
- `/tides lag` now also says the sea height in use and how it was found (and what the world's settings say when they differ), plus how many open-sea columns the last survey found, so a wrong height shows straight away.
- `Stacked.seaLevel` no longer keeps the level's own sea level for good if it was asked before the stack could be read.
- Built; checked by compiling. Not run in a stacked world.
