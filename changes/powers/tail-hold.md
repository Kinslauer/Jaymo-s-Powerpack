# hang small animals by the tail: click to shake, hold to kill
- **Tail grab**: sneak + right-click (as picking up an animal always worked), or F + a tap of attack, at a small wild animal (a fox, a rabbit, a chicken, a modded raccoon; no bigger than 0.8 by 1.0 blocks, not a pet, not one going for you) with an empty main hand takes it by the tail and hangs it upside down from the right hand. Hung there it can't bite or squirm free, and it picks nothing up. Right-click sets it down, sneak + right-click throws it, as with anything carried. Pets are still picked up in your arms.
- **Shake**: a click of attack shakes it, and whatever is in its mouth or hands falls out in front of you (a fox's catch).
- **Hold to kill**: holding attack makes it struggle harder and kills it after 2 seconds, or 0.7 seconds with a weapon or a tool in the off hand. It dies as anything you kill does, whole, at your feet.
- **Live fish**: the same now; a click shakes a fish held by the tail and holding attack kills it (a tap used to kill it).
- `core.TailHold` (new, attachments `tail_wring`, `tail_shaken`, payload `tail_press`), `Carry.grabByTail`, `Carry.pickUp(.., byTail)`, `combat.Bash` tap, client `TailHoldClient` (new), `CarryPose.tailHold`, `HeldInput`, `ComboClashClient`, `BashClient`; `FishingRealClient`'s old tap-to-kill removed. Game test `TailHoldTests`.
- Built in PR checks; not played.
