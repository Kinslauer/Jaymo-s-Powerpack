# guard flick - locked on, F held, flick up or down for high or low guard
- **Flick to swap guards**: locked on in combat mode with F held, a mouse flick up puts the guard straight on the high line and a flick down on the low line, with the wheel's click and the line's name over the hotbar (`GuardLineScroll.flickTo`). Flicks never reach the long or hanging guard (only the wheel does), and a flick to the line you're already on does nothing. Free view (not locked on) is unchanged: only the wheel swaps.
- **Wobble no longer drops your line**: with F held, a flick to the side must be plain (12 units, at least twice its travel up or down) before it moves the weapon to that side, so a small mouse wobble no longer sends a high or low guard back to the middle line (`FlickStanceClient`). Without F, flicks are as before.
- **F always brings a middle guard**: pressing F while locked on now puts the guard on the middle line too, the weapon on its left or right side (it used to keep the flicked side's line) (`GuardLineScroll.raised`).
- **The wheel with F held while locked on** is always the guard's, never the lock's body aim (`LockOnClient.scroll` stands aside).
- Built; not played.
