# Fixes from the review of the recent agent PRs: shield bypasses, Scouter traces, belt throwables
- **Raised shield**: the frontal block (commit d41d1fd, "Fix frontal shield defense") now lets through what vanilla says no shield stops (the shield's `bypassedBy` damage types, such as the Warden's sonic boom) and piercing arrows, instead of stopping everything in front.
- **Scouter Forensic Mode**: a mob with a long custom name, or a blow from a long-named weapon, no longer breaks the trace packet (`ZFighterSensesNet.ForensicTraces` cuts names to the packet's limits instead of failing to send).
- **Hold Drop to Throw KKP**: holding Q with a belt throwable lobs it as before (`Throwables.lob`), so it still goes off, instead of KKP throwing it as a plain item (`HoldDropThrowMixin`).
- Built; not played in game.
