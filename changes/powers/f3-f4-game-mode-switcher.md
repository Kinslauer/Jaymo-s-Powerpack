# F3+F4 game mode switcher works again
- **F3 combos mended at every start** (`KeyConflicts.mendDebugKeys`): the debug modifier (the F3 you hold for F3+F4, F3+B, F3+G, F3+T...) goes back on F3 whenever it has no key, and Debug Options comes off F4 whenever it shares the game mode switcher's key. Andy's game had both: the modifier unbound (cause unknown) and Debug Options on F4, so F3+F4 did nothing.
- **No key question for the F3 debug keys** (`UnboundKeyAsk`): the F3 screen names Debug Options, which the pack leaves unbound, so the "press a key" question could come up for it (most likely how it landed on F4). It never asks about a debug key now.
- Built; not played.
