# spears at polearm length, couched in first person
- **Length**: every spear (the game's wooden to netherite spears, the primitive, leaf and Huntsman's spears, and
  WeaponMod's spears) is now as long in the hand as the glaive and the other polearms. The game's spears keep their
  held-out pose; ours stand at the side like the other polearms. The primitive spear has a long in-hand sprite of its
  own (a fire-hardened stick) so it isn't a fat 16-pixel stick blown up.
- **First person**: a spear is held couched, levelled under the arm with the point out ahead at what you look at, the
  pose the game gives a spear charge. A blow is a jab straight ahead along the shaft instead of the sideways hand swing.
  A spear charge (right click held, the game's spears) starts already couched instead of standing up first.
  First-person Model shows the first-person hands while a spear is out (on its body's arm the spear stood at the side).
- client/combat/SpearCouch (which items, the couch, the charge start), client/mixin/SpearCouchFirstPersonMixin,
  bits/mixin/FirstPersonModelMountedHandsMixin; models: minecraft spear_in_hand, armory primitive/leaf/huntsmans spear,
  held_3d weaponmod spear.*.
- Built; not played. The angles are the game's own charge pose, worked out from its code, not checked in game.
