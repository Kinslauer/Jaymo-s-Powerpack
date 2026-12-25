# combat rebuild, step 2 - every weapon kind on the new core
- Andy (2026-12-25, pick c2): "We make our own clips in Cleave's format, one weapon kind after another". Swords, daggers,
  rapiers, axes, maces, hammers, staffs, spears and polearms now fight on the same core as the greatsword, in combat mode:
  blade hits on body parts, clashes, walls, trails and the camera kick, with their own guard, walk, run and strokes.
- **Strokes** (`fight/Style`): sword, dagger, axe, mace, staff and polearm cut, answer back and chop; the rapier thrusts, cuts
  and lunges; the spear thrusts twice and sweeps; the hammer swings and slams. Light weapons are quick and barely slow your
  walk, heavy ones are slow and do.
- **Reach is the weapon's own length**: `tools/weapon_lengths.py` measures every weapon's model, so what cuts is what's drawn,
  plus 0.4 blocks (`Style.REACH`); a spear's thrust carries 0.5 further and a rapier's half that (`Style.LUNGE`).
- Clips are written by `tools/gen_fight_clips.py`. In first person your hands ride higher, so the strokes cross your view.
- A quarterstaff blocks, so First-person Model hid it like a shield; it's drawn in your hands again.
- Blunt weapons land on the part they strike but take nothing off.
- Switch: `weapons` in `config/jaymospowers/fight.properties` (off = the greatsword only). Fists and claws' boxing come later.
- Game tests: every style's clips match its strokes, and 11 weapons each land every stroke on what stands before them.
