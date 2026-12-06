# fishing - visible bobber nibbles and strike-on-nibble hookset
- **Visible nibbles**: Fish drawn to a baited hook now swim nose-first right up to the bait (`AT_HOOK = 0.25`) instead of dipping the bobber from 1.2 blocks away, hold at the bait for 12 ticks on each nibble, then back away for 12 ticks before approaching again (`FishBites`).
- **Strike on any nibble**: Using the rod during any nibble's 12-tick window sets the hook solid on that nibbling fish, consumes bait (or rolls lure snap), and starts the fight immediately (`FishBites.strikeNibble`, `FishBite.strike`).
- Built; not played.
