# Dodge, dash and perfect dodge on the new fight core
- Step 4 of the combat rebuild. A dodge works because the blade misses the body that moved. There is no moment where nothing can hurt you: one caught late, or stepping into the cut, is hit.
- **Dodge** (Left Alt, `dodge` in `config/jaymospowers/fight.properties`): a quick step of about 2.6 blocks the way you're moving, for 11 stamina, back with no key held. Held, it goes on into a roll (about 4.1 blocks, 13 in all), and held through that, down into prone. Pressed as you land it's the landing roll. Jump just after a step back is still the only backflip.
- **Dash** (`dash`): the same key in the air in combat mode, once a jump, about 2.3 blocks: to the side, back, or ahead.
- **Perfect dodge** (`perfect_dodge`): a blade that goes through where you stood no more than 5 ticks after you moved, and would have hit you there, gives the stamina back and makes your next stroke within 1.5 seconds land 1.3x as hard. Only blades of the new core count, not arrows or a plain mob's blow.
- **Strokes and guard**: a dodge can cut a stroke's wind-up and the end of its recovery, never the live blade or its follow-through. It drops the guard, which comes back up unable to parry if you kept holding it.
- With `dodge` off the key does nothing on the ground, and the dive off an edge and the landing roll are off too. Zoom, the tricks in the air and Chrono's moves stay on the key.
- Back on the dodge: the landing roll, the backflip, the leap off a mount, the Arsenal's quick feet, Darktide's and the Web's, Corrupted mode's blink, Spell Engine's roll and evasion, the mana spirit's pull, the low gap a roll fits through, and the poses that give way to it.
- New: `fight/Dodge`, `client/fight/DodgeClient`, `client/fight/EvadePose`, clips in `fight/clips/evade.json` (`tools/gen_fight_clips.py`), `DodgeTests`.
- Game tests pass. Not played, and first person not seen.
