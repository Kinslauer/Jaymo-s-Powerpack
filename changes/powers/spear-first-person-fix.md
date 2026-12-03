# spear in first person: one spear, couched along your view
- **One spear, not two**: with a spear out, First-person Model drew the first-person spear and also kept your body's
  arm in view holding its own third-person spear (the small spear that bobbed about by the crosshair, and the arm that
  swung in on every blow in Andy's clips). The body's arms and their items now hide while a spear is in either hand,
  the way they do for maps and guns.
- **The couch**: the spear lies along your view, coming in from the bottom corner on its side with the point out ahead,
  just under the crosshair. Before, it was the game's spear-charge pose turned about the hand, which put the butt end
  behind your eye, so the spear covered the right edge of the screen as one huge flat sprite.
- **A blow** draws the spear back a little, then thrusts it out along the shaft and brings it back (no sideways swing,
  no upright stab). **A charge** (right click held, the game's spears) stays couched and braces a little forward
  instead of standing the spear up.
- client/combat/SpearCouch (the couch is now set from where the shaft lies in view: GRIP, AIM, GRIP_ALONG),
  client/mixin/SpearCouchFirstPersonMixin, bits/mixin/FirstPersonModelMountedHandsMixin (hideArmsAndItems).
- Built; not played. The couch was checked against a projection of the game's own first-person maths, not in game.
