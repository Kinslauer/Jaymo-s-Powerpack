# The Within: switch strings in the editor, and bare hands always on the rack
- **Wraps always hang**: the leather wraps for bare hands hang on the rack's first peg from the start, learnt or not (Andy's picks, 2026-12-15).
- **Boxing styles you haven't learnt** show in the editor (via the wraps, and "Other bare hands" steps through all three): their default string and punch list, only to look at. Setting a blow, its version, Footings and Shadowbox wait until the style is learnt; a line says so. Bare-hand executions can be set from any of them.
- **Switch in the header**: `<` and `>` arrows beside "Your string: ..." step through everything on your rack (bare hands, then each weapon) without going back to the rack; the server reopens the editor on it (`WithinEditor.SWITCH`). The pegs still work.
- Classes: `core.within.WithinRack` (kinds, viewHands, hands), `core.within.WithinEditor` (mayView, SWITCH), `client.combat.WithinEditorScreen`.
- The figure doesn't act out punches (there are no punch clips for it to play, as before). Built in CI; not played.
