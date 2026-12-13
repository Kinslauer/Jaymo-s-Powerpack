# ] wheel: the Magic ring
- (Andy, 2026-12-13: the H menu's magic "should go to the wheel as well, under a new tab called Magic") With Jaymo's Powers, the Magic screen is now also the ] wheel's **Magic** ring, after Powers on Tab. It holds the same kinds as the Magic page (Everyday, Rituals, Sorcery, Choices), then their spells.
- On the ring: **Whisper** opens its line to type in, Enter sends and Esc goes back; changing a choice keeps the ring open; **Tab** goes on to the wheel's first ring, and right click, Backspace or the middle on the kinds goes back to the wheel. It has no menu bar over it.
- **Counterspell** has a slot of its own on the ring for anyone who knows it: it answers the cast in sight, or says "Nothing is being cast in sight to answer." (The Magic key and the H page still try Counterspell first, as before.)
- A spell cast on the ring is handed to Powers, so a quick tap of ] casts it again. A choice or a whisper isn't repeated.
- The H menu's Magic page and Page Up are unchanged.
- The server tells each player's game whether they have magic and Counterspell, once a second when that changes (`MagicMenu.Known`).
- `MagicMenu` (Known, `key(player, wheel)`, the "counter" pick), `MagicKeys` (the shares, the ring's open), `MagicScreen` (`fromWheel`, the Counterspell kind), `MenuCompat`; lang `magic-screen.json`.
- Not built locally (the PR checks build it); not played.
