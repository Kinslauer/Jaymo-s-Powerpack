# movement picks - eight moves to go with the bullet jump
Andy's picks from the movement list (Dec 14). The bullet jump now needs 60 Agility without an air jump and costs 2 feathers.
- **Charged launch**: in a slide, hold Jump to charge (the slide stops slowing while you hold); let go to launch. A full
  charge (12 ticks) goes 45% faster and 30% higher and costs 4 feathers instead of 2; a short tap is the plain launch.
  Sparks while charging, a burst at full. Fixes the slide launch, which never fired before (`BulletJump`, `BulletJumpClient`,
  `FreerunClient`, `ChargeJumpMixin`).
- **Steep launch**: looking well up (past about 50 degrees), the launch's lift cap rises from 0.62 toward 0.95, so a
  bullet jump can go nearly straight up (`BulletJump.launch`).
- **Launch off a wall**: Jump on a wall (the kick off a wall run, or grabbing from a wall slide), then Jump again within
  7 ticks to bullet jump off it, spending the air jump as usual (`BulletJumpClient.takes`).
- **Wall-to-wall kick**: kicking off a wall toward a facing wall within 4 blocks turns you to it, and you can run the far
  wall even if you ran it already this air, up to 8 switches, each within a second of the kick (`Freerun.switchRun`,
  `FreerunClient.tryRunAcross`).
- **Wall hang**: on a wall run or cling, or just off one, draw a bow, crossbow, spear or trident to stop and hang on the
  wall for up to 3 seconds to aim, sinking slowly. 1 feather; once per wall face each time you're off the ground. Jump
  kicks off as usual (`WallHang`, `FreerunClient.tickHang`).
- **Aimed glide**: falling with a bow, crossbow, spear or trident drawn, you float down slowly for up to 1.5 seconds per
  time in the air, keeping most of your speed. 1 feather every half second. Only for those who can bullet jump (an air
  jump or 60 Agility) (`AimGlide`, `AimGlideClient`).
- **Momentum roll**: after a bullet jump, the air roll (Sprint, with the Air Roll perk) works any time in the flight and
  keeps all your speed instead of capping it; it ends a glide (`RunMovesClient.airRoll`).
- **Landing slide**: hold Sneak as you come down from a jump at speed and you land straight into a slide; within 4
  seconds of a bullet jump the server takes it without a run-up (`Slide.valid`, `FreerunClient.tryLandingSlide`).
- Reason only, not in Vanilla+. Built by PR checks only; not played.
