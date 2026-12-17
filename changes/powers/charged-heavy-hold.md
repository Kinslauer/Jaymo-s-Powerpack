# charged heavies hold at the end of the wind-up
- **Charged heavies** (Andy, 2026-12-17: they "slowly go through the whole animation when they should play the start, and hold there, releasing at full speed when you let go"): with the key held, a blow's wind-up now plays at its normal pace, eases to a stop over its last couple of ticks and holds there while you charge. It no longer creeps through the motion for 2 s. Let go, it runs into the blow in 3 ticks as before, now never slower than its own pace: the hold point sits at least 3 ticks of motion before the blow. Better Combat swings, our own poses (fists, Z Fighter, Web, Chrono, ape, katana forms) and the first-person stance all follow it.
- Before the server says it's held, your own swing plays the first ticks of its wind-up at full pace (was a 0.08x creep from the first tick), then waits for the hold.
- The Killing Cleave's double blow still needs a 2 s charge (`HeavyHold.FULL`); there's no longer a slow creep to show when you've got there.
- `combat/HeavyHold` (`Hold.at`/`wound`/`held`, `FULL`, `SETTLE`), `client/combat/HeavyHoldClient.Better` (`PREDICT_REACH`, `predicted`).
- Very short blows (3 ticks or less to the hit, such as a riposte held into a heavy) can't hold far into their wind-up, and their let-go still runs a little under full pace.
- Built; not played.
