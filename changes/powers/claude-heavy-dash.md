# A held heavy waits in its own wind-up, goes along through a dash, and finishes as the attack it began
- **Heavy attacks**: the attack you start is the one that lands. Held, its motion creeps on to the end of its wind-up (over 2 seconds) and waits there; let go, it runs on into the blow 3 ticks later. One red star as it turns heavy, no repeating flash. Katana heavies keep the cut they began with (with the draw slash's damage) and Z Fighters' no longer start over. New `HeavyHold`, `HeavyHoldClient`, `AnimStateMixin`; `ComboClashCompat` and each set's pose.
- **Dash**: you can dash (and roll or flip on from it) with a heavy wound up. It fires as you come to a stop, whether or not the button is still held.
- A click let go before it's a heavy is a plain blow, held back by at most a tick.
- Built; not played. A blood's own move (bite, beam) has no pose of ours to hold and draws the game's arm swing.
