# wall stab pose - both hands on the hilt, free look
- **Third person**: both hands on the hilt over the head, the blade driven into the wall, legs hanging with soft knees. It settles in over a few ticks and lets go the same way.
- **Look around**: the body turns half way with your look and the head the rest. Looking along or away from the wall one hand lets go and swings out for balance, and the arm on the wall's side keeps the blade, so turning the other way switches arms (the blade is drawn in that hand, and whatever the off hand held is out of sight meanwhile). The blade turns to point into the wall whichever way you face.
- **First person**: the blade sits up at the top of the view, dug into the wall on the side of the screen the wall is on, and crosses over as you look around; looking away from the wall it's out of sight.
- Classes: client `freerun/WeaponStabPose`, `mixin/WeaponStabFirstPersonMixin`; hooked into `FreerunLivingRendererMixin`, `FreerunModelMixin`, `FreerunAvatarRendererMixin`.
- Built; not played. The arm and blade angles are knobs at the top of `WeaponStabPose` and the mixin.
