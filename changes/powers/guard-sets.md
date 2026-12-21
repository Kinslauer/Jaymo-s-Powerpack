# guards per weapon, the long guard blocks, new long and low poses
- **Each kind of weapon has its own guards** (Andy): a shield holds the middle guard only; light weapons and swords
  (daggers, claws, fist weapons, rapiers, swords, greatswords) the high, middle, low, hanging and long guards; every
  other weapon the high, middle and low guards. F held and the wheel step only through those. Raising a guard starts on
  the middle one, or the nearest one you kept.
- **Choose your own**: the character menu's Strings & Styles tab has a Guards page, open to everyone. Click a guard to add it or take it away (one always stays), Default puts a
  row back. Saved, and kept through death. `GuardSets`.
- **The long guard blocks like the others** (Andy): it used to let 65% of every cut and blunt blow from the front
  through. It stops all of it now, and still parries a thrust sooner and a cut later.
- **Long guard pose** (Andy: as the spear is couched): the hilt before the hip, the point up at the foe's face.
  **Low guard pose** (Andy: kendo's gedan): the hands low in front, the point at the foe's knees. Every weapon's
  stance clips, and the plain pose used where there are none (`tools/gen_weapon_stances.py`, `ParryPose`).
- Every stance now has a long and a hanging clip: claws and fist weapons had neither, and only swords, rapiers and
  pairs hung, so those guards showed the middle or high pose.
- **First-person guards rebuilt** (`GuardHold`): the game turns a blocking weapon itself, and our guard was laid on top
  of that turn, which pointed the blade down out of view. The game's turn is taken out and each of the five guards lies
  where it should: across under the crosshair, across over it, low toward the knees, couched at the face, or hanging. The blade
  eases from one to the next, and a long or hanging guard held after you let F go stays drawn.
- Bare fists still step through their boxing styles.
- Cost: one small matrix worked out per frame while your own guard is up; nothing per tick.
- Built; not played. The poses were checked by measuring where each points, not in the game.
