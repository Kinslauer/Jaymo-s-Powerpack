# Vanilla+: hang small animals by the tail: click to shake, hold to kill
- Without Powers, the same as Powers' tail grab: sneak + right-click, or F + a tap of attack, at a small wild animal with an empty main hand hangs it upside down by the tail from the right hand; a click of attack shakes out what it holds, holding attack kills it (2 seconds, 0.7 with a weapon or a tool in the off hand). Right-click sets it down, sneak + right-click throws it.
- Live fish held by the tail: a click now shakes it and holding attack kills it.
- `pw.core.TailHold` (new), `pw.core.Carry.grabByTail` (an animal held stays still at your feet and is never put in water), `pw.combat.Bash` tap, `pw.client.TailHoldClient` (new), `FishCarryPose` (the animal hangs upside down, struggling), `HeldInputMixin`, `BashClient`; `FishingRealClient`'s old tap-to-kill removed. Its legs don't flop as in Powers.
- Built in PR checks; not played.
