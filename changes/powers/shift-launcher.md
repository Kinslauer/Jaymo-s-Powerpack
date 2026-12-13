# The launcher is Shift + attack, buffered
- **Launcher** (Andy: "change the launcher to a buffered crouch (shift) + attack, like deepwoken does it"): in combat mode, on the ground, Shift and a click within 0.3 s of each other, in either order, throw the launcher. Shift tapped or held both count, and a click a moment before Shift turns that blow into the launcher if it hasn't landed yet.
- It can come anywhere in the string and takes the place of the next blow; the string starts over after it, hit or miss. It shows a yellow star: it goes through a plain block, but a parry in its window still meets it. Holding the click doesn't wind it into a heavy.
- Its wait stays 6 seconds; while it waits, Shift + click is a plain blow. You follow the launched foe with Jump as before.
- Jump + held attack is just a heavy again, and Jump always jumps (the old launcher hold is gone).
- A foe who hasn't seen you, or is asleep, downed, chokeable or worn down for a quick kill still gets the stealth kill, Quiet Word or finisher: those come first.
- **Air slam**: Shift + attack on a juggled foe in the air, with the same 0.3 s buffer either way: Shift just after a juggle blow turns it into the slam.
- **Takedowns** (Chrono, Web) come only from the skill bar now; Shift + attack no longer asks for one.
- Classes: `compat.ComboClashCompat` (`Launch`, `launchAsked`, `launch`, `restartString`, `Held` loses its jump), `client.compat.ComboClashClient` (`LAUNCHER_WINDOW`, `launcherClick`, `shiftTick`; Shift no longer makes the click step aside), `mortal.AirCombo` (`launcherReady`, `SLAM_WINDOW`, `shifts`, `slam`), `combat.Takedowns`; removed `ClashLauncherInputMixin`, `client.combat.TakedownClient`.
- Built by the PR checks only (no local build: JDK 25 can't be downloaded in this session); not played.
