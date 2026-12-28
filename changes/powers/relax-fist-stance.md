# Boxing and bare-hand stances relax two seconds after a fight's last action
- **Fists come down**: with bare hands or boxing gear, the fighting stance holds for 2 seconds after an attack, guard, evade, grapple, charged punch
  or power key, then the normal idle, walk and run take over. Each new action starts the 2 seconds again. No more torsos floating over their legs
  as fighters close a long distance.
- Combat mode, targeting and the fight's keys stay on while the arms are down (`FightMode.FIST_TICKS`, `SwingAnim.fistsUp`).
- **NPCs** do the same after their bare-hand strokes and guards (`MobSwingPose`). With Kingdoms, pit and street boxers hold their own style's guard
  in and just after an exchange (`KingdomsCompat.recentBoxer`).
- **Fang Gauntlets**: the raised arms come down with the same timer.
- Built, and the timing checked outside the game. Not played.
