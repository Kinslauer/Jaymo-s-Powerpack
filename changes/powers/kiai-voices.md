# Kiai voices
- **The breath out at the click** now plays: a soft breath through the nose, made from shaped noise (`sounds/kiai/breath.ogg`, mono), so Iai's click home has its kiai.
- **The other eleven kiai** can be made on your PC: `python tools/voices/make_voices.py --kiai` designs one kendo fighter's voice with VoxCPM2 and makes men, kote, dō, tsuki, yaaah, ei, sei, tō, ya-tō, hah and the lock's "nnh, ya" into `sounds/kiai/`, then writes their sounds.json entries (`tools/gen_kiai_sounds.py`). A clip already there is skipped; delete one to remake it. `--limit=3` makes only the first few, to hear them.
- `tools/gen_kiai_sounds.py` now edits only the kiai entries in sounds.json, leaving the rest of the file's layout as it is.
- Reason only. The voice mode isn't run here (no GPU); only the breath was made and checked.
