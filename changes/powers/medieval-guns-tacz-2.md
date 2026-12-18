# TaCZ reloads at your pace
- A TaCZ gun's reload can run quicker or slower than its gunpack says. Kingdoms writes the pace on the gun as the reload starts (`JaymoReloadPace`): a Marksman's quicker reload, the Ranger's harness, Speed Load, slower when you're short of what the gun asks. The server moves the reload's start a little each tick, so the rounds go in that much sooner. On your screen the gun's animations run at the same pace while the reload lasts.
- A Gunslinger's gun just drawn comes up to the eye quicker: Kingdoms writes the haste on the gun for that second (`JaymoAimHaste`), and TaCZ's aim time is cut by it on the server and on your screen.
- Classes: armory/TaczReloadPace, mixin/tacz/TaczAimHasteMixin, client mixin/tacz/TaczAimHasteClientMixin, mixin/tacz/TaczReloadPaceMixin, client armory/TaczReloadPaceClient, client mixin/tacz/TaczReloadAnimPaceMixin.
- Built; not played.
