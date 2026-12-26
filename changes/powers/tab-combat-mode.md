# Tab enters and leaves combat mode
- (Andy, 2026-12-26: "tab should enter and exit combat mode now too") **A tap of Tab** takes you into combat mode, and the next takes you out. Going in, a weapon already in your hand stays there; with none, the belt's comes to hand (the one last used first), and its shield to an empty off hand. A pickaxe or other tool trades places with the weapon. Going out, everything goes back on the belt, as before. With nothing on the belt you go in with what you hold.
- This takes the place of the tap that swapped hand and belt; hold Tab for the menu to swap. Caps Lock, the ] wheel and a hit still put combat mode on.
- **Arsenal and Darktide** (with a form out): a tap goes in like anyone's, and in combat mode it still swaps stance or form. Sneak + Tab leaves.
- F still blocks only in combat mode.
- Classes: `ToolbeltScreen`, `Toolbelt` (`DRAW`, in place of `TAP`), `FightModeClient`; tests in `armory/ToolbeltTests`.
- Built, game tests run; not played.
