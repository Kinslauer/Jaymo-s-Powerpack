# standing down - holster or leave combat mode to calm pets and beasts
- **Standing down** (Andy's holster picks, 2026-12-17): turning combat mode off by your own hand (the combat key or the ] wheel), or, with combat mode off, putting your weapon away with Tab's bare hands, stands you down (`combat/StandDown`, `StandDown.Off` packet, `SINCE` synced to you). With your fists up in combat mode, bare hands are still a fight. It ends at your next blow, when combat mode comes back on, or (bare hands) when a weapon is back in your hand.
- For the first 5 s a blow taken or a hostile in sight doesn't put combat mode back on (`FightingClient.stoodDown`); bare hands also lower your guard to a locked-on person, as leaving combat mode does.
- **Your pets** drop the people and animals they were set on and come back to heel with a whine (cats purr) for as long as you stay stood down; a monster on you they keep fighting.
- **Another player's pet** set on you settles unless its owner is in the fight. **Wild wolves, polar bears and llamas** angry at you let it go within 2 to 5 s; bees, endermen, piglins and golems keep their anger.
- **Shields**: a shield left in the off hand doesn't count against you, but anyone who has seen you bash, throw, slam, charge or uppercut with one knows it for a weapon and won't be calmed while you hold it (`SHIELD_KNOWN`, saved).
- **Treachery**: striking one you calmed within 2 minutes means standing down won't calm them for 5 minutes.
- Built; not played.
